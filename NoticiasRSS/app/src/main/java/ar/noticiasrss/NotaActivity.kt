package ar.noticiasrss

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import android.view.Gravity
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.browser.customtabs.CustomTabsIntent

class NotaActivity : AppCompatActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val medio = Catalogo.medio(intent.getStringExtra("medio") ?: "clarin")
        val titulo = intent.getStringExtra("titulo") ?: ""
        val link = intent.getStringExtra("link") ?: ""
        val resumen = intent.getStringExtra("resumen") ?: ""
        val contenido = intent.getStringExtra("contenido") ?: ""
        val imagen = intent.getStringExtra("imagen")
        val fecha = intent.getLongExtra("fecha", 0L)
        val autor = intent.getStringExtra("autor") ?: ""

        val raiz = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setBackgroundColor(BG) }
        val cab = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL; setPadding(dp(20), dp(20), dp(20), dp(8)) }
        cab.addView(botonIcono(R.drawable.ic_back, "Volver") { finish() })
        cab.agregar(android.view.View(this), 0, 1, 1f)
        cab.agregar(botonIcono(R.drawable.ic_share, "Compartir enlace") { compartir(titulo, link) }, dp(44), dp(44))
        raiz.agregar(cab)

        val cuerpo = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(20), dp(8), dp(20), dp(16)) }
        val fuente = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
        fuente.addView(LogoView(this, 28).also { it.mostrar(medio) })
        val meta = listOf(medio.nombre, intent.getStringExtra("seccion") ?: "", Texto.hace(fecha)).filter { it.isNotEmpty() }
        fuente.agregar(texto(meta.joinToString(" · "), 13f, MU), 0, WRAP, 1f, l = 8)
        cuerpo.agregar(fuente)
        cuerpo.agregar(texto(titulo, 28f, TX, true, true).apply { setLineSpacing(0f, 1.1f) }, t = 14)
        if (autor.isNotEmpty()) cuerpo.agregar(texto("Por $autor", 13f, MU), t = 8)
        if (imagen != null) {
            val img = imagenRedonda(14)
            cuerpo.agregar(img, MATCH, dp(190), t = 14)
            Imagenes.cargar(img, imagen, dp(700))
        }
        val completo = Texto.plano(contenido).length > Texto.plano(resumen).length + 100
        val html = if (completo) contenido else resumen
        cuerpo.agregar(texto(Texto.spanned(html), 16f, TX).apply { setLineSpacing(0f, 1.4f); setTextIsSelectable(true) }, t = 16)
        if (!completo) cuerpo.agregar(texto("El feed de ${medio.nombre} trae solo el resumen. La nota completa está en el sitio del medio.", 13f, MU), t = 14)
        raiz.agregar(ScrollView(this).apply { addView(cuerpo) }, MATCH, 0, 1f)

        val pie = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(20), dp(12), dp(20), dp(16)); setBackgroundColor(SF) }
        val boton = LinearLayout(this).apply {
            gravity = Gravity.CENTER; minimumHeight = dp(52)
            background = ripple(fondo(AC, 14)); isClickable = true
            contentDescription = "Abrir la nota en Chrome en modo incógnito"
            setOnClickListener { abrirIncognito(this@NotaActivity, link) }
        }
        boton.addView(icono(R.drawable.ic_incognito, AC_TX, 24))
        boton.agregar(texto("Abrir en Chrome incógnito", 16f, AC_TX, true), WRAP, WRAP, l = 10)
        pie.agregar(boton)
        pie.agregar(texto("Pestaña privada de Chrome: sin historial ni cookies, se borra al cerrarla.", 12f, MU).apply { gravity = Gravity.CENTER }, t = 8)
        raiz.agregar(pie)
        setContentView(raiz)
    }

    private fun compartir(titulo: String, link: String) {
        val i = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, "$titulo\n$link")
        startActivity(Intent.createChooser(i, "Compartir enlace"))
    }

    companion object {
        /**
         * Chrome ignora el pedido de incógnito de apps de terceros (solo lo acepta de Google), así que se usa
         * una pestaña efímera de Chrome (Custom Tab): sin historial ni cookies, se borra al cerrarla.
         * Necesita Chrome 137 o más nuevo; si no está, se copia el enlace y no se abre nada en modo normal.
         */
        /** Chrome declara la categoría EphemeralBrowsing en su servicio de Custom Tabs desde la versión 137. */
        private fun soportaEfimera(ctx: Context, paquete: String): Boolean =
            ctx.packageManager.queryIntentServices(Intent("android.support.customtabs.action.CustomTabsService"), PackageManager.GET_RESOLVED_FILTER)
                .any { it.serviceInfo?.packageName == paquete && it.filter?.hasCategory("androidx.browser.customtabs.category.EphemeralBrowsing") == true }

        fun abrirIncognito(ctx: Context, url: String) {
            val chrome = "com.android.chrome"
            if (soportaEfimera(ctx, chrome)) {
                val t = CustomTabsIntent.Builder().setShareState(CustomTabsIntent.SHARE_STATE_OFF).build()
                t.intent.setPackage(chrome).putExtra("androidx.browser.customtabs.extra.ENABLE_EPHEMERAL_BROWSING", true)
                try { t.launchUrl(ctx, Uri.parse(url)); return } catch (_: ActivityNotFoundException) {}
            }
            (ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager).setPrimaryClip(ClipData.newPlainText("Enlace", url))
            Toast.makeText(ctx, "Tu Chrome no permite abrir incógnito desde la app (hace falta Chrome 137 o más nuevo). Copié el enlace: pegalo en una pestaña de incógnito.", Toast.LENGTH_LONG).show()
        }
    }
}
