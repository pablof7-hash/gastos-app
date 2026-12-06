package ar.noticiasrss

import android.content.Intent
import android.os.Bundle
import android.view.Gravity
import android.view.ViewGroup
import android.widget.LinearLayout
import androidx.appcompat.app.AppCompatActivity
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView

class PaisActivity : AppCompatActivity() {
    private class Fila(val seccion: String?, val medio: Medio?)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val pais = Catalogo.pais(intent.getStringExtra("pais") ?: "ar")
        val filas = ArrayList<Fila>()
        for ((g, ms) in pais.grupos) {
            if (g.isNotEmpty()) filas.add(Fila(g, null))
            ms.forEach { filas.add(Fila(null, it)) }
        }

        val raiz = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setBackgroundColor(BG) }
        val cab = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; setPadding(dp(20), dp(20), dp(20), dp(12)) }
        cab.addView(botonIcono(R.drawable.ic_back, "Volver al mapa") { finish() })
        cab.agregar(bandera(pais.code, 30), WRAP, WRAP, l = 12)
        val tit = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        tit.agregar(texto(pais.nombre, 28f, TX, true, true))
        tit.agregar(texto("${pais.medios.size} medios", 12f, MU))
        cab.agregar(tit, 0, WRAP, 1f, l = 12)
        raiz.agregar(cab)

        val lista = RecyclerView(this).apply {
            layoutManager = LinearLayoutManager(this@PaisActivity)
            setPadding(dp(20), 0, dp(20), dp(16)); clipToPadding = false
            adapter = object : RecyclerView.Adapter<RecyclerView.ViewHolder>() {
                override fun getItemCount() = filas.size
                override fun getItemViewType(i: Int) = if (filas[i].medio == null) 0 else 1
                override fun onCreateViewHolder(parent: ViewGroup, t: Int): RecyclerView.ViewHolder {
                    val lp = RecyclerView.LayoutParams(MATCH, WRAP)
                    return if (t == 0) object : RecyclerView.ViewHolder(texto("", 12f, MU, true).apply { letterSpacing = 0.08f; layoutParams = lp; setPadding(0, dp(14), 0, dp(6)) }) {}
                    else FilaMedio(this@PaisActivity.let { FilaMedioView(it) }.also { it.layoutParams = lp.apply { bottomMargin = dp(8) } })
                }
                override fun onBindViewHolder(h: RecyclerView.ViewHolder, i: Int) {
                    val f = filas[i]
                    if (h is FilaMedio) h.vista.mostrar(f.medio!!) { abrir(f.medio) }
                    else (h.itemView as android.widget.TextView).text = f.seccion!!.uppercase()
                }
            }
        }
        raiz.agregar(lista, MATCH, 0, 1f)
        setContentView(raiz)
    }

    private class FilaMedio(val vista: FilaMedioView) : RecyclerView.ViewHolder(vista)

    private fun abrir(m: Medio) = startActivity(Intent(this, MedioActivity::class.java).putExtra("medio", m.id))
}

/** Fila de la lista de medios: logo, nombre, ciudad, idioma. */
class FilaMedioView(ctx: android.content.Context) : LinearLayout(ctx) {
    private val logo = LogoView(ctx, 44)
    private val nombre = ctx.texto("", 16f, TX, true)
    private val sub = ctx.texto("", 12f, MU)
    private val idioma = ctx.texto("", 11f, MU, true).apply { setPadding(ctx.dp(6), ctx.dp(2), ctx.dp(6), ctx.dp(2)); background = ctx.fondo(0, 6, BD) }

    init {
        orientation = HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        minimumHeight = ctx.dp(60)
        setPadding(ctx.dp(14), ctx.dp(6), ctx.dp(14), ctx.dp(6))
        background = ctx.ripple(ctx.fondo(SF, 14, BD))
        isClickable = true
        addView(logo)
        val col = LinearLayout(ctx).apply { orientation = VERTICAL }
        col.agregar(nombre); col.agregar(sub)
        agregar(col, 0, WRAP, 1f, l = 12)
        agregar(idioma, WRAP, WRAP, r = 8)
        agregar(ctx.icono(R.drawable.ic_next, MU), WRAP, WRAP)
    }

    fun mostrar(m: Medio, alClick: () -> Unit) {
        logo.mostrar(m)
        nombre.text = m.nombre
        sub.text = m.sub
        idioma.text = m.idioma
        idioma.visibility = if (m.idioma.isEmpty()) GONE else VISIBLE
        contentDescription = "${m.nombre}, ${m.sub}"
        setOnClickListener { alClick() }
    }
}
