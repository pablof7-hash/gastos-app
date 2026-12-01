package ar.cortesenre

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.content.pm.ActivityInfo
import android.graphics.Bitmap
import android.os.Bundle
import android.view.View
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.OnBackPressedCallback
import androidx.appcompat.app.AppCompatActivity
import ar.cortesenre.databinding.ActivityWebBinding
import org.json.JSONArray
import org.json.JSONObject

/** Muestra páginas del ENRE (gráfico, mapa oficial, tablas) o el mapa propio de cortes cercanos. */
class WebActivity : AppCompatActivity() {

    companion object {
        const val EXTRA_TITULO = "titulo"
        const val EXTRA_URLS = "urls"
        const val EXTRA_MAPA = "mapa"
        const val EXTRA_HORIZONTAL = "horizontal"
        const val EXTRA_JS = "js"
        const val EXTRA_ARCHIVO = "archivo"

        /** Abre el mapa propio con los cortes del reporte, centrado en (focoLat, focoLon). */
        fun abrirMapa(ctx: Context, r: Reporte, focoLat: Double, focoLon: Double) {
            val o = JSONObject()
            o.put("lat", r.lat)
            o.put("lon", r.lon)
            o.put("radioKm", r.radioKm)
            o.put("foco", JSONObject().put("lat", focoLat).put("lon", focoLon))
            val arr = JSONArray()
            r.puntos.forEach { p ->
                arr.put(
                    JSONObject()
                        .put("lat", p.lat).put("lon", p.lon)
                        .put("e", p.empresa?.nombre ?: "")
                        .put("t", p.tension.name)
                        .put("titulo", p.titulo)
                        .put("loc", p.localidad)
                        .put("partido", p.partido)
                        .put("u", p.usuarios)
                        .put("norm", p.normalizacion)
                        .put("alim", p.alimentador)
                        .put("d", Analisis.distanciaKm(r.lat, r.lon, p.lat, p.lon))
                )
            }
            o.put("puntos", arr)
            val archivo = java.io.File(ctx.cacheDir, "mapa.json")
            archivo.writeText(o.toString())
            ctx.startActivity(
                Intent(ctx, WebActivity::class.java)
                    .putExtra(EXTRA_MAPA, true)
                    .putExtra(EXTRA_TITULO, "Mapa de cortes")
                    .putExtra(EXTRA_ARCHIVO, archivo.absolutePath)
            )
        }

        fun abrirUrls(ctx: Context, titulo: String, urls: List<String>, horizontal: Boolean = false, jsAlCargar: String? = null) {
            ctx.startActivity(
                Intent(ctx, WebActivity::class.java)
                    .putExtra(EXTRA_TITULO, titulo)
                    .putExtra(EXTRA_URLS, urls.toTypedArray())
                    .putExtra(EXTRA_HORIZONTAL, horizontal)
                    .putExtra(EXTRA_JS, jsAlCargar)
            )
        }
    }

    private lateinit var b: ActivityWebBinding
    private var urls: List<String> = emptyList()
    private var intento = 0

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        b = ActivityWebBinding.inflate(layoutInflater)
        setContentView(b.root)
        b.toolbar.title = intent.getStringExtra(EXTRA_TITULO)
        b.toolbar.setNavigationIcon(R.drawable.ic_arrow_back)
        b.toolbar.setNavigationOnClickListener { finish() }

        // El gráfico del ENRE se lee mejor acostado: se permite girar libremente
        if (intent.getBooleanExtra(EXTRA_HORIZONTAL, false)) {
            requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_FULL_SENSOR
        }

        with(b.web.settings) {
            javaScriptEnabled = true
            domStorageEnabled = true
            useWideViewPort = true
            loadWithOverviewMode = true
            builtInZoomControls = true
            displayZoomControls = false
            setSupportZoom(true)
        }

        val esMapa = intent.getBooleanExtra(EXTRA_MAPA, false)
        b.web.webViewClient = object : WebViewClient() {
            override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
                b.progreso.visibility = View.VISIBLE
            }

            override fun onPageFinished(view: WebView?, url: String?) {
                b.progreso.visibility = View.GONE
                if (esMapa) view?.evaluateJavascript("render(${datosMapa()})", null)
                else intent.getStringExtra(EXTRA_JS)?.let { view?.evaluateJavascript(it, null) }
            }

            override fun onReceivedError(view: WebView?, req: WebResourceRequest?, err: WebResourceError?) {
                if (req?.isForMainFrame == true) siguiente()
            }

            override fun onReceivedHttpError(view: WebView?, req: WebResourceRequest?, resp: WebResourceResponse?) {
                if (req?.isForMainFrame == true && (resp?.statusCode ?: 0) >= 400) siguiente()
            }
        }

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if (!esMapa && b.web.canGoBack()) b.web.goBack() else finish()
            }
        })

        if (esMapa) {
            // Se carga con una URL base https para que los pedidos a OpenStreetMap lleven un Referer,
            // como pide su política de uso de mosaicos
            val html = assets.open("mapa.html").bufferedReader().use { it.readText() }
            b.web.loadDataWithBaseURL("https://ar.cortesenre.app/mapa", html, "text/html", "utf-8", null)
        } else {
            urls = intent.getStringArrayExtra(EXTRA_URLS)?.toList().orEmpty()
            cargar()
        }
    }

    private fun cargar() {
        if (intento < urls.size) b.web.loadUrl("${urls[intento]}?v=${System.currentTimeMillis()}")
    }

    /** Si el servidor principal del ENRE falla se prueba el alternativo. */
    private fun siguiente() {
        intento++
        if (intento < urls.size) cargar()
        else {
            b.progreso.visibility = View.GONE
            b.web.loadDataWithBaseURL(
                null,
                "<html><body style='font-family:sans-serif;padding:24px'><h3>No se pudo abrir la página del ENRE</h3>" +
                    "<p>Revisá la conexión e intentá de nuevo.</p></body></html>",
                "text/html", "utf-8", null
            )
        }
    }

    /** Datos del mapa: los escribe la pantalla de servicios en un archivo, porque este visor corre en otro proceso. */
    private fun datosMapa(): String =
        intent.getStringExtra(EXTRA_ARCHIVO)?.let { runCatching { java.io.File(it).readText() }.getOrNull() } ?: "null"

    // Al salir de la pantalla (otra app, pantalla apagada) la página deja de ejecutar código:
    // así un mapa o un gráfico abierto no gasta batería en segundo plano.
    override fun onPause() {
        b.web.onPause()
        b.web.pauseTimers()
        super.onPause()
    }

    override fun onResume() {
        super.onResume()
        b.web.resumeTimers()
        b.web.onResume()
    }

    override fun onDestroy() {
        b.web.stopLoading()
        (b.web.parent as? android.view.ViewGroup)?.removeView(b.web)
        b.web.destroy()
        super.onDestroy()
        // El visor corre en su propio proceso (":web" en el manifiesto). Al salir de la pantalla se lo termina:
        // así no quedan hilos ni procesos del motor web (Chromium) corriendo después de ver el mapa o el gráfico.
        if (isFinishing) android.os.Process.killProcess(android.os.Process.myPid())
    }
}
