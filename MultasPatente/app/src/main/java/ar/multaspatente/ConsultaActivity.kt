package ar.multaspatente

import android.annotation.SuppressLint
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import org.json.JSONObject
import org.json.JSONTokener

/**
 * Abre cada sitio oficial en un WebView, completa la patente, espera a que la persona
 * resuelva el captcha, envía la consulta y muestra el resultado arriba de la página.
 */
class ConsultaActivity : AppCompatActivity() {

    companion object {
        const val EXTRA_PATENTE = "patente"
        const val EXTRA_SITIOS = "sitios"
        private const val TICK_MS = 900L
        private const val MAX_CARGA_MS = 45_000L
        private const val MAX_ENVIO_MS = 45_000L
    }

    enum class Fase(val terminal: Boolean) { CARGANDO(false), CAPTCHA(false), ENVIANDO(false), LIMPIO(true), MULTAS(true), RESULTADO(true), ERROR(true) }

    private inner class Panel(val sitio: Sitio, val web: WebView) {
        var fase = Fase.CARGANDO
        var desde = SystemClock.elapsedRealtime()
        var cargas = 0
        var cargasAlEnviar = 0
        var captchaMostrado = false
        var texto = ""
        var mensaje = ""
        lateinit var pestana: TextView
    }

    private lateinit var patente: String
    private val paneles = ArrayList<Panel>()
    private var actual = 0
    private val handler = Handler(Looper.getMainLooper())
    private var corriendo = false

    private lateinit var estadoTitulo: TextView
    private lateinit var estadoCuerpo: TextView
    private lateinit var verMas: TextView
    private lateinit var estadoCaja: LinearLayout
    private lateinit var acciones: LinearLayout
    private lateinit var webs: FrameLayout
    private var expandido = false

    private val tick = object : Runnable {
        override fun run() {
            if (!corriendo) return
            for (p in paneles) if (!p.fase.terminal) sondear(p)
            handler.postDelayed(this, TICK_MS)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        patente = intent.getStringExtra(EXTRA_PATENTE) ?: run { finish(); return }
        val sitios = (intent.getStringArrayExtra(EXTRA_SITIOS) ?: arrayOf(Sitio.CABA.name, Sitio.PBA.name)).map { Sitio.valueOf(it) }

        val raiz = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }

        // Encabezado: volver + chapa + compartir.
        val cab = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(12), dp(12), dp(12), dp(8))
        }
        cab.addView(botonIcono(R.drawable.ic_back, "Volver") { finish() })
        cab.addView(View(this), LinearLayout.LayoutParams(0, 1, 1f))
        cab.addView(chapa(patente, 20f))
        cab.addView(View(this), LinearLayout.LayoutParams(0, 1, 1f))
        cab.addView(botonIcono(R.drawable.ic_share, "Compartir resultado") { compartir() })
        raiz.agregar(cab)

        // Pestañas por jurisdicción.
        val tabs = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; setPadding(dp(12), 0, dp(12), 0) }
        raiz.agregar(tabs)

        // Tarjeta de estado / resultado.
        estadoCaja = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(14), dp(12), dp(14), dp(12))
            background = fondo(SF, 14, BD)
        }
        estadoTitulo = texto("", 17f, TX, true)
        estadoCuerpo = texto("", 14f, MU).apply { setTextIsSelectable(true) }
        verMas = texto("Ver todo", 13f, AC, true).apply {
            setPadding(0, dp(6), 0, 0)
            setOnClickListener { expandido = !expandido; pintar() }
        }
        acciones = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        estadoCaja.agregar(estadoTitulo)
        estadoCaja.agregar(estadoCuerpo, t = 4)
        estadoCaja.agregar(verMas)
        estadoCaja.agregar(android.widget.HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false; addView(acciones)
        }, t = 10)
        raiz.agregar(estadoCaja, l = 12, t = 10, r = 12)

        webs = FrameLayout(this).apply { background = fondo(SF, 14, BD); clipToOutline = true; outlineProvider = android.view.ViewOutlineProvider.BACKGROUND }
        raiz.agregar(webs, alto = 0, peso = 1f, l = 12, t = 10, r = 12, b = 12)

        for ((i, s) in sitios.withIndex()) {
            val p = Panel(s, crearWeb())
            p.web.webViewClient = clienteDe(p)
            p.pestana = texto("", 14f, TX, true).apply {
                gravity = Gravity.CENTER
                setPadding(dp(12), dp(9), dp(12), dp(9))
                setOnClickListener { mostrar(i) }
            }
            tabs.agregar(p.pestana, ancho = 0, peso = 1f, l = if (i == 0) 0 else 4, r = if (i == sitios.size - 1) 0 else 4)
            webs.addView(p.web, FrameLayout.LayoutParams(MATCH, MATCH))
            paneles += p
            p.web.loadUrl(s.url)
        }
        if (paneles.size < 2) tabs.visibility = View.GONE

        setContentView(raiz)
        mostrar(0)
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun crearWeb(): WebView = WebView(this).apply {
        settings.javaScriptEnabled = true
        settings.domStorageEnabled = true
        settings.useWideViewPort = true
        settings.loadWithOverviewMode = true
        settings.builtInZoomControls = true
        settings.displayZoomControls = false
        settings.setSupportMultipleWindows(false)
        CookieManager.getInstance().setAcceptCookie(true)
        CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)
        webChromeClient = WebChromeClient()
        setDownloadListener { url, _, _, _, _ ->
            if (url.startsWith("http")) abrirFuera(url)
            else Toast.makeText(context, "Ese archivo sólo se puede bajar desde el navegador: tocá «Abrir en el navegador».", Toast.LENGTH_LONG).show()
        }
    }

    private fun clienteDe(p: Panel) = object : WebViewClient() {
        override fun onPageFinished(view: WebView, url: String) { p.cargas++ }

        override fun shouldOverrideUrlLoading(view: WebView, req: WebResourceRequest): Boolean {
            val host = req.url.host ?: return false
            // El sitio oficial y el captcha de Google quedan adentro; cualquier otro enlace va al navegador.
            val adentro = host.endsWith("gob.ar") || host.endsWith("google.com") || host.endsWith("gstatic.com")
            if (!adentro) abrirFuera(req.url.toString())
            return !adentro
        }
    }

    // ---- Máquina de estados de cada sitio ----

    private fun sondear(p: Panel) {
        p.web.evaluateJavascript(p.sitio.scriptEstado(patente)) { crudo ->
            if (isDestroyed) return@evaluateJavascript
            val o = try {
                val s = JSONTokener(crudo).nextValue() as? String
                if (s == null) null else JSONObject(s)
            } catch (e: Exception) { null }
            procesar(p, o)
        }
    }

    private fun procesar(p: Panel, o: JSONObject?) {
        if (p.fase.terminal) return
        val ahora = SystemClock.elapsedRealtime()
        val form = o?.optBoolean("form") == true
        when (p.fase) {
            Fase.CARGANDO, Fase.CAPTCHA -> {
                if (o != null && form && o.optBoolean("llenado")) {
                    if (p.fase == Fase.CARGANDO) cambiar(p, Fase.CAPTCHA)
                    if (!p.captchaMostrado && o.optBoolean("captchaVisible")) {
                        p.captchaMostrado = true
                        p.web.evaluateJavascript(p.sitio.scriptVerCaptcha, null)
                    }
                    if (o.optBoolean("token")) {
                        p.cargasAlEnviar = p.cargas
                        p.desde = ahora
                        cambiar(p, Fase.ENVIANDO)
                        p.web.evaluateJavascript(p.sitio.scriptEnviar, null)
                    }
                } else if (p.fase == Fase.CARGANDO && ahora - p.desde > MAX_CARGA_MS) {
                    terminar(p, Fase.ERROR, "El sitio no cargó el formulario de consulta. Puede estar caído o haber cambiado. Probá «Reintentar» o abrilo en el navegador.", "")
                }
            }
            Fase.ENVIANDO -> {
                if (o != null && o.optBoolean("listo")) evaluarRespuesta(p, o, form)
                if (!p.fase.terminal && ahora - p.desde > MAX_ENVIO_MS)
                    terminar(p, Fase.ERROR, "El sitio no respondió a tiempo.", "")
            }
            else -> {}
        }
    }

    private fun evaluarRespuesta(p: Panel, o: JSONObject, form: Boolean) {
        val texto = o.optString("texto")
        val error = o.optString("error")
        if (p.sitio.navegaAlEnviar) {
            if (p.cargas <= p.cargasAlEnviar) return // todavía no llegó la página de respuesta
            val recorte = Resumen.recortar(texto, patente)
            when {
                o.optBoolean("limpio") -> terminar(p, Fase.LIMPIO, "", recorte)
                form && error.isNotBlank() -> terminar(p, Fase.ERROR, error, "")
                Resumen.tieneMontos(recorte) -> terminar(p, Fase.MULTAS, "", recorte)
                else -> terminar(p, Fase.RESULTADO, "", recorte)
            }
        } else {
            when {
                o.optBoolean("limpio") -> terminar(p, Fase.LIMPIO, "", texto)
                o.optBoolean("multas") -> terminar(p, Fase.MULTAS, "", texto)
                error.isNotBlank() -> terminar(p, Fase.ERROR, error, "")
            }
        }
    }

    private fun cambiar(p: Panel, f: Fase) {
        p.fase = f
        pintar()
    }

    private fun terminar(p: Panel, f: Fase, mensaje: String, texto: String) {
        p.fase = f
        p.mensaje = mensaje
        p.texto = texto
        if (f != Fase.ERROR) p.web.evaluateJavascript(p.sitio.scriptVerResultado, null)
        // Si este sitio terminó y el otro espera el captcha, pasamos al otro.
        val i = paneles.indexOf(p)
        if (i == actual) {
            val otro = paneles.indexOfFirst { it !== p && it.fase == Fase.CAPTCHA }
            if (otro >= 0 && f != Fase.ERROR) {
                handler.postDelayed({ if (!isDestroyed) mostrar(otro) }, 2500)
                Toast.makeText(this, "${p.sitio.corto}: listo. Seguimos con ${paneles[otro].sitio.corto}…", Toast.LENGTH_SHORT).show()
            }
        }
        pintar()
    }

    private fun reintentar(p: Panel) {
        p.fase = Fase.CARGANDO
        p.desde = SystemClock.elapsedRealtime()
        p.captchaMostrado = false
        p.texto = ""; p.mensaje = ""
        p.web.loadUrl(p.sitio.url)
        pintar()
    }

    // ---- Interfaz ----

    private fun mostrar(i: Int) {
        actual = i
        expandido = false
        for ((k, p) in paneles.withIndex()) p.web.visibility = if (k == i) View.VISIBLE else View.INVISIBLE
        pintar()
    }

    private fun colorDe(f: Fase) = when (f) {
        Fase.CARGANDO, Fase.ENVIANDO -> MU
        Fase.CAPTCHA -> AMBAR
        Fase.LIMPIO -> VERDE
        Fase.MULTAS, Fase.ERROR -> ROJO
        Fase.RESULTADO -> AC
    }

    private fun pintar() {
        if (paneles.isEmpty()) return
        for ((k, p) in paneles.withIndex()) {
            val sel = k == actual
            p.pestana.text = "● ${p.sitio.corto}"
            p.pestana.setTextColor(if (sel) TX else MU)
            p.pestana.background = fondo(if (sel) SF2 else BG, 12, if (sel) colorDe(p.fase) else BD)
            val s = android.text.SpannableString(p.pestana.text)
            s.setSpan(android.text.style.ForegroundColorSpan(colorDe(p.fase)), 0, 1, 0)
            p.pestana.text = s
        }
        val p = paneles[actual]
        val nombre = p.sitio.nombre
        val (titulo, cuerpo) = when (p.fase) {
            Fase.CARGANDO -> "Abriendo el sitio de $nombre…" to "Completando la patente en el formulario oficial."
            Fase.CAPTCHA -> "Tocá «No soy un robot» abajo" to "La patente ya está cargada. Si Google te pide elegir imágenes, completalas; cuando el captcha quede tildado, la consulta se envía sola."
            Fase.ENVIANDO -> "Consultando…" to "Esperando la respuesta de $nombre."
            Fase.LIMPIO -> "Sin infracciones en $nombre" to p.texto.ifBlank { "El sitio informa que la patente no registra infracciones." }
            Fase.MULTAS -> "Registra infracciones en $nombre" to p.texto
            Fase.RESULTADO -> "Respuesta de $nombre" to p.texto.ifBlank { "Revisá el detalle en la página de abajo." }
            Fase.ERROR -> "No se pudo completar la consulta" to p.mensaje
        }
        estadoTitulo.text = titulo
        estadoTitulo.setTextColor(if (p.fase == Fase.CAPTCHA || p.fase.terminal) colorDe(p.fase) else TX)
        estadoCuerpo.text = cuerpo
        val largo = p.fase.terminal && cuerpo.lines().size > 6
        estadoCuerpo.maxLines = if (largo && !expandido) 6 else Int.MAX_VALUE
        estadoCuerpo.ellipsize = if (largo && !expandido) android.text.TextUtils.TruncateAt.END else null
        verMas.visibility = if (largo) View.VISIBLE else View.GONE
        verMas.text = if (expandido) "Ver menos" else "Ver todo"
        estadoCaja.background = fondo(SF, 14, if (p.fase.terminal || p.fase == Fase.CAPTCHA) colorDe(p.fase) else BD)

        acciones.removeAllViews()
        fun accion(t: String, icono: Int, f: () -> Unit) {
            acciones.addView(boton(t, false, icono, f).apply { minimumHeight = dp(38); setPadding(dp(12), dp(6), dp(12), dp(6)) },
                LinearLayout.LayoutParams(WRAP, WRAP).apply { marginEnd = dp(8) })
        }
        if (p.fase != Fase.CARGANDO && p.fase != Fase.ENVIANDO) accion("Reintentar", R.drawable.ic_refresh) { reintentar(p) }
        accion("Abrir en el navegador", R.drawable.ic_abrir) { abrirFuera(p.sitio.url) }
    }

    private fun abrirFuera(url: String) {
        try { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }
        catch (e: Exception) { Toast.makeText(this, "No hay navegador disponible", Toast.LENGTH_SHORT).show() }
    }

    private fun compartir() {
        val sb = StringBuilder("Infracciones de la patente ${Patente.formatear(patente)}\n")
        for (p in paneles) {
            sb.append("\n").append(p.sitio.nombre).append(": ")
            sb.append(when (p.fase) {
                Fase.LIMPIO -> "sin infracciones"
                Fase.MULTAS -> "registra infracciones"
                Fase.RESULTADO -> "ver detalle"
                Fase.ERROR -> "no se pudo consultar"
                else -> "consulta sin terminar"
            })
            if (p.fase == Fase.MULTAS || p.fase == Fase.RESULTADO) sb.append("\n").append(p.texto.lines().take(40).joinToString("\n"))
            sb.append("\n")
        }
        startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, sb.toString().trim()), "Compartir"))
    }

    // ---- Ciclo de vida: nada sigue corriendo fuera de esta pantalla ----

    override fun onResume() {
        super.onResume()
        for (p in paneles) p.web.onResume()
        corriendo = true
        handler.removeCallbacks(tick)
        handler.post(tick)
    }

    override fun onPause() {
        corriendo = false
        handler.removeCallbacksAndMessages(null)
        for (p in paneles) p.web.onPause()
        super.onPause()
    }

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        for (p in paneles) {
            (p.web.parent as? ViewGroup)?.removeView(p.web)
            p.web.stopLoading()
            p.web.destroy()
        }
        paneles.clear()
        super.onDestroy()
    }
}
