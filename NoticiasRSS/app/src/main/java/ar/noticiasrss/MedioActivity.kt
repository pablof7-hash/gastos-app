package ar.noticiasrss

import android.content.Intent
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import androidx.swiperefreshlayout.widget.SwipeRefreshLayout
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import android.content.res.ColorStateList
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class MedioActivity : AppCompatActivity() {
    private lateinit var medio: Medio
    private var idx = 0
    private var job: Job? = null
    private var carga = 0
    private var notas: List<Nota> = emptyList()
    private lateinit var estado: TextView
    private lateinit var swipe: SwipeRefreshLayout
    private lateinit var lista: RecyclerView
    private lateinit var cargando: ProgressBar
    private lateinit var error: LinearLayout
    private lateinit var errorTxt: TextView
    private val chips = ArrayList<TextView>()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        medio = Catalogo.medio(intent.getStringExtra("medio") ?: "clarin")
        val raiz = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setBackgroundColor(BG) }

        val cab = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL; setPadding(dp(20), dp(20), dp(20), dp(8)) }
        cab.addView(botonIcono(R.drawable.ic_back, "Volver") { finish() })
        cab.agregar(LogoView(this, 44).also { it.mostrar(medio) }, dp(44), dp(44), l = 12)
        val tit = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        tit.agregar(texto(medio.nombre, 22f, TX, true, true))
        estado = texto("Feed RSS", 12f, MU)
        tit.agregar(estado)
        cab.agregar(tit, 0, WRAP, 1f, l = 12, r = 8)
        cab.addView(botonIcono(R.drawable.ic_refresh, "Actualizar feed") { cargar(true) })
        raiz.agregar(cab)

        if (medio.feeds.size > 1) {
            val fila = LinearLayout(this).apply { setPadding(dp(20), dp(4), dp(20), dp(12)) }
            medio.feeds.forEachIndexed { i, f ->
                val ch = texto(f.nombre, 14f, TX, true).apply {
                    gravity = Gravity.CENTER; minHeight = dp(44); setPadding(dp(16), 0, dp(16), 0)
                    isClickable = true
                    setOnClickListener { if (idx != i) { idx = i; pintarChips(); cargar(false) } }
                }
                chips.add(ch); fila.agregar(ch, WRAP, WRAP, r = 8)
            }
            raiz.agregar(HorizontalScrollView(this).apply { isHorizontalScrollBarEnabled = false; addView(fila) })
            pintarChips()
        }

        val zona = FrameLayout(this)
        lista = RecyclerView(this).apply {
            layoutManager = LinearLayoutManager(this@MedioActivity)
            setPadding(dp(20), 0, dp(20), dp(16)); clipToPadding = false
            adapter = Adaptador()
        }
        swipe = SwipeRefreshLayout(this).apply {
            setColorSchemeColors(AC); setProgressBackgroundColorSchemeColor(SF)
            setOnRefreshListener { cargar(true) }
            addView(lista)
        }
        zona.addView(swipe, FrameLayout.LayoutParams(MATCH, MATCH))
        cargando = ProgressBar(this).apply { indeterminateTintList = ColorStateList.valueOf(AC) }
        zona.addView(cargando, FrameLayout.LayoutParams(dp(40), dp(40), Gravity.CENTER))
        error = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER; setPadding(dp(32), 0, dp(32), 0); visibility = View.GONE }
        errorTxt = texto("", 15f, TX).apply { gravity = Gravity.CENTER }
        error.agregar(errorTxt)
        val reintentar = texto("Reintentar", 15f, AC_TX, true).apply {
            gravity = Gravity.CENTER; minHeight = dp(48); setPadding(dp(24), 0, dp(24), 0)
            background = ripple(fondo(AC, 12)); isClickable = true
            setOnClickListener { cargar(true) }
        }
        error.agregar(reintentar, WRAP, WRAP, t = 16)
        zona.addView(error, FrameLayout.LayoutParams(MATCH, MATCH))
        raiz.agregar(zona, MATCH, 0, 1f)
        setContentView(raiz)
        cargar(false)
    }

    private fun pintarChips() {
        chips.forEachIndexed { i, c ->
            val on = i == idx
            c.setTextColor(if (on) AC_TX else TX)
            c.background = ripple(fondo(if (on) AC else SF, 22, if (on) AC else BD))
        }
    }

    private fun cargar(forzar: Boolean) {
        job?.cancel()
        val token = ++carga
        val feed = medio.feeds[idx]
        error.visibility = View.GONE
        if (!swipe.isRefreshing) cargando.visibility = View.VISIBLE
        job = lifecycleScope.launch {
            try {
                notas = Repo.cargar(feed.url, forzar)
                (lista.adapter as Adaptador).notifyDataSetChanged()
                lista.scrollToPosition(0)
                estado.text = "Feed RSS · actualizado " + SimpleDateFormat("HH:mm", Locale("es", "AR")).format(Date(Repo.actualizado(feed.url)))
            } catch (e: Exception) {
                if (e is kotlinx.coroutines.CancellationException) throw e
                notas = emptyList()
                (lista.adapter as Adaptador).notifyDataSetChanged()
                errorTxt.text = "No se pudo cargar ${medio.nombre} · ${feed.nombre}.\n${e.message ?: "Error de red"}\nRevisá la conexión y probá de nuevo."
                error.visibility = View.VISIBLE
            } finally {
                if (token == carga) {
                    cargando.visibility = View.GONE
                    swipe.isRefreshing = false
                }
            }
        }
    }

    private fun abrir(n: Nota) = startActivity(
        Intent(this, NotaActivity::class.java)
            .putExtra("medio", medio.id).putExtra("seccion", medio.feeds[idx].nombre)
            .putExtra("titulo", n.titulo).putExtra("link", n.link)
            .putExtra("resumen", n.resumenHtml.take(60_000)).putExtra("contenido", n.contenidoHtml.take(120_000))
            .putExtra("imagen", n.imagen).putExtra("fecha", n.fecha).putExtra("autor", n.autor)
    )

    private inner class Adaptador : RecyclerView.Adapter<RecyclerView.ViewHolder>() {
        override fun getItemCount() = notas.size
        override fun getItemViewType(i: Int) = if (i == 0) 0 else 1

        override fun onCreateViewHolder(parent: ViewGroup, t: Int): RecyclerView.ViewHolder {
            val ctx = this@MedioActivity
            val raiz = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL; layoutParams = RecyclerView.LayoutParams(MATCH, WRAP); isClickable = true; background = ripple(fondo(0, 0)) }
            if (t == 0) {
                val img = imagenRedonda(14).also { it.id = R.id.v_img }
                raiz.agregar(img, MATCH, dp(190), b = 10)
                raiz.agregar(texto("", 22f, TX, true, true).apply { id = R.id.v_titulo; setLineSpacing(0f, 1.1f) })
                raiz.agregar(texto("", 14f, MU).apply { id = R.id.v_resumen; maxLines = 3; ellipsize = android.text.TextUtils.TruncateAt.END; setLineSpacing(0f, 1.15f) }, t = 8)
                raiz.agregar(texto("", 12f, AC, true).apply { id = R.id.v_meta }, t = 8, b = 6)
            } else {
                raiz.agregar(View(ctx).apply { setBackgroundColor(BD) }, MATCH, 1)
                val fila = LinearLayout(ctx).apply { setPadding(0, dp(14), 0, dp(14)) }
                val col = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
                col.agregar(texto("", 17f, TX, true, true).apply { id = R.id.v_titulo; maxLines = 4; ellipsize = android.text.TextUtils.TruncateAt.END; setLineSpacing(0f, 1.05f) })
                col.agregar(texto("", 12f, MU).apply { id = R.id.v_meta }, t = 6)
                fila.agregar(col, 0, WRAP, 1f, r = 12)
                fila.agregar(imagenRedonda(10).also { it.id = R.id.v_img }, dp(84), dp(84))
                raiz.addView(fila)
            }
            return object : RecyclerView.ViewHolder(raiz) {}
        }

        override fun onBindViewHolder(h: RecyclerView.ViewHolder, i: Int) {
            val n = notas[i]; val v = h.itemView
            val img = v.findViewById<android.widget.ImageView>(R.id.v_img)
            v.findViewById<TextView>(R.id.v_titulo).text = n.titulo
            v.findViewById<TextView>(R.id.v_resumen)?.let { it.text = n.resumen; it.visibility = if (n.resumen.isEmpty()) View.GONE else View.VISIBLE }
            v.findViewById<TextView>(R.id.v_meta).text = listOf(medio.feeds[idx].nombre, Texto.hace(n.fecha)).filter { it.isNotEmpty() }.joinToString(" · ")
            if (n.imagen != null) { img.visibility = View.VISIBLE; Imagenes.cargar(img, n.imagen, dp(if (i == 0) 600 else 200)) }
            else { img.tag = null; img.setImageDrawable(null); img.visibility = if (i == 0) View.GONE else View.INVISIBLE }
            v.setOnClickListener { abrir(n) }
        }
    }
}
