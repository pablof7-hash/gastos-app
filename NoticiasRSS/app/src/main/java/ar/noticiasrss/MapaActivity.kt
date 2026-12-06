package ar.noticiasrss

import android.content.Context
import android.content.Intent
import android.graphics.Canvas
import android.graphics.Paint
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import androidx.appcompat.app.AppCompatActivity

class MapaActivity : AppCompatActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        col.agregar(encabezado("Noticias del mundo", "Tocá un país para ver sus medios"))
        col.agregar(MapaLayout(this, Catalogo.paises) { abrirPais(it) })
        col.agregar(texto("PAÍSES CON FEEDS", 12f, MU, true).apply { letterSpacing = 0.08f }, l = 20, t = 12, r = 20, b = 8)
        for (p in Catalogo.paises) {
            val n = p.medios.size
            val fila = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                minimumHeight = dp(52)
                setPadding(dp(14), dp(4), dp(14), dp(4))
                background = ripple(fondo(SF, 14, BD))
                isClickable = true
                contentDescription = "${p.nombre}, $n medios"
                setOnClickListener { abrirPais(p) }
            }
            fila.agregar(bandera(p.code, 30), WRAP, WRAP)
            fila.agregar(texto(p.nombre, 15f, TX, true), 0, WRAP, 1f, l = 12)
            fila.agregar(texto("$n medios", 12f, MU), WRAP, WRAP, r = 8)
            fila.agregar(icono(R.drawable.ic_next, MU), WRAP, WRAP)
            col.agregar(fila, l = 20, r = 20, b = 8)
        }
        col.setPadding(0, 0, 0, dp(16))
        setContentView(ScrollView(this).apply { setBackgroundColor(BG); addView(col) })
    }

    private fun abrirPais(p: Pais) = startActivity(Intent(this, PaisActivity::class.java).putExtra("pais", p.code))
}

/** Mapa de puntos (recorte Américas + Europa) con un marcador y una etiqueta tocable por país. */
class MapaLayout(ctx: Context, private val paises: List<Pais>, private val alElegir: (Pais) -> Unit) : FrameLayout(ctx) {
    private val chips = ArrayList<Pair<Pais, View>>()
    private val pTierra = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF2E3645.toInt(); strokeCap = Paint.Cap.ROUND }
    private val pLinea = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = AC; alpha = 180; strokeWidth = ctx.dp(1).toFloat() }
    private val pHalo = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = AC; alpha = 56 }
    private val pNucleo = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = AC }
    private var puntos = FloatArray(0)
    private fun dp(v: Int) = context.dp(v)

    init {
        setWillNotDraw(false)
        for (p in paises) {
            val chip = LinearLayout(ctx).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(ctx.dp(8), 0, ctx.dp(12), 0)
                background = ctx.ripple(ctx.fondo(SF, 18, AC))
                isClickable = true
                contentDescription = p.nombre
                setOnClickListener { alElegir(p) }
            }
            chip.agregar(ctx.bandera(p.code, 20), WRAP, WRAP)
            chip.agregar(ctx.texto(p.nombre, 13f, TX, true), WRAP, WRAP, l = 6)
            addView(chip, LayoutParams(WRAP, ctx.dp(36)))
            chips.add(p to chip)
        }
    }

    private fun escala() = measuredWidth / MapaDatos.LON_SPAN
    private fun px(lon: Float) = (lon - MapaDatos.LON0) * escala()
    private fun py(lat: Float) = (MapaDatos.LAT_TOP - lat) * escala()

    override fun onMeasure(w: Int, h: Int) {
        val ancho = MeasureSpec.getSize(w)
        val alto = (MapaDatos.LAT_SPAN * ancho / MapaDatos.LON_SPAN).toInt()
        for (c in chips) c.second.measure(MeasureSpec.makeMeasureSpec(ancho, MeasureSpec.AT_MOST), MeasureSpec.makeMeasureSpec(dp(36), MeasureSpec.EXACTLY))
        setMeasuredDimension(ancho, alto)
    }

    override fun onSizeChanged(w: Int, h: Int, ow: Int, oh: Int) {
        val src = MapaDatos.puntos
        puntos = FloatArray(src.size)
        for (i in 0 until src.size / 2) { puntos[i * 2] = px(src[i * 2]); puntos[i * 2 + 1] = py(src[i * 2 + 1]) }
        pTierra.strokeWidth = w * 0.0092f
    }

    override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
        for ((p, v) in chips) {
            val x = px(p.lon); val y = py(p.lat)
            val ancho = v.measuredWidth
            var izq = if (p.chipIzq) x - dp(12) - ancho else x + dp(12)
            izq = maxOf(dp(4).toFloat(), minOf(izq, (width - ancho - dp(4)).toFloat()))
            val arriba = (y + dp(p.chipDy)).coerceAtLeast(dp(2).toFloat())
            v.layout(izq.toInt(), arriba.toInt(), izq.toInt() + ancho, arriba.toInt() + v.measuredHeight)
        }
    }

    override fun onDraw(c: Canvas) {
        c.drawPoints(puntos, pTierra)
        val d = resources.displayMetrics.density
        for ((p, v) in chips) {
            val x = px(p.lon); val y = py(p.lat)
            val ex = if (p.chipIzq) v.right.toFloat() else v.left.toFloat()
            c.drawLine(x, y, ex, (v.top + v.bottom) / 2f, pLinea)
            c.drawCircle(x, y, 9 * d, pHalo)
            c.drawCircle(x, y, 4 * d, pNucleo)
        }
    }
}
