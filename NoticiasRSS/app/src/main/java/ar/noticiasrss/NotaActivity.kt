package ar.noticiasrss

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.Gravity
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity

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
        pie.agregar(texto("Se abre una pestaña privada, sin historial ni cookies.", 12f, MU).apply { gravity = Gravity.CENTER }, t = 8)
        raiz.agregar(pie)
        setContentView(raiz)
    }

    private fun compartir(titulo: String, link: String) {
        val i = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, "$titulo\n$link")
        startActivity(Intent.createChooser(i, "Compartir enlace"))
    }

    companion object {
        /** Pide a Chrome una pestaña de incógnito; si Chrome no está instalado, copia el enlace. */
        fun abrirIncognito(ctx: Context, url: String) {
            val i = Intent(Intent.ACTION_VIEW, Uri.parse(url))
                .setPackage("com.android.chrome")
                .putExtra("com.google.android.apps.chrome.EXTRA_OPEN_NEW_INCOGNITO_TAB", true)
                .putExtra("com.android.browser.application_id", ctx.packageName)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            try {
                ctx.startActivity(i)
            } catch (e: ActivityNotFoundException) {
                (ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager).setPrimaryClip(ClipData.newPlainText("Enlace", url))
                Toast.makeText(ctx, "Chrome no está instalado. Copié el enlace.", Toast.LENGTH_LONG).show()
            }
        }
    }
}
