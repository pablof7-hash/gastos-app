package ar.ticketocr

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.View
import com.google.android.material.color.MaterialColors
import kotlin.math.max
import kotlin.math.min

/**
 * Barras verticales de una sola serie (un solo color, sin leyenda: el título de la tarjeta la nombra).
 * Barras finas con punta redondeada de 4dp apoyadas en la línea base; tocar una barra muestra su valor.
 */
class BarChartView @JvmOverloads constructor(context: Context, attrs: AttributeSet? = null) : View(context, attrs) {

    data class Barra(val etiqueta: String, val valor: Double, val textoValor: String)

    private var barras: List<Barra> = emptyList()
    private var seleccion = -1

    private val dp = resources.displayMetrics.density
    private val colorBarra = MaterialColors.getColor(this, com.google.android.material.R.attr.colorPrimary)
    private val colorTexto = MaterialColors.getColor(this, com.google.android.material.R.attr.colorOnSurface)
    private val colorTexto2 = MaterialColors.getColor(this, com.google.android.material.R.attr.colorOnSurfaceVariant)
    private val colorEje = MaterialColors.getColor(this, com.google.android.material.R.attr.colorOutlineVariant)

    private val pBarra = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val pEje = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = colorEje; strokeWidth = 1 * dp }
    private val pEtiqueta = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textSize = 11 * dp; textAlign = Paint.Align.CENTER; color = colorTexto2
    }
    private val pValor = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textSize = 12 * dp; textAlign = Paint.Align.CENTER; color = colorTexto; isFakeBoldText = true
    }
    private val path = Path()
    private val rect = RectF()

    fun setDatos(datos: List<Barra>) {
        barras = datos
        // Por defecto se resalta el último día (hoy)
        seleccion = datos.lastIndex
        contentDescription = datos.joinToString(", ") { "${it.etiqueta}: ${it.textoValor}" }
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        if (barras.isEmpty()) return
        val alturaEtiqueta = 18 * dp
        val alturaValor = 20 * dp
        val base = height - alturaEtiqueta
        val tope = alturaValor
        val maximo = barras.maxOf { it.valor }.takeIf { it > 0 } ?: 1.0
        val ancho = width.toFloat() / barras.size
        val anchoBarra = min(28 * dp, ancho * 0.5f)
        val radio = 4 * dp

        canvas.drawLine(0f, base, width.toFloat(), base, pEje)

        barras.forEachIndexed { i, b ->
            val cx = ancho * i + ancho / 2
            val alto = ((base - tope) * (b.valor / maximo)).toFloat()
            if (b.valor > 0) {
                val h = max(alto, 2 * dp)
                rect.set(cx - anchoBarra / 2, base - h, cx + anchoBarra / 2, base)
                val r = min(radio, h)
                path.reset()
                // Solo las esquinas superiores redondeadas: la barra queda anclada a la base
                path.addRoundRect(rect, floatArrayOf(r, r, r, r, 0f, 0f, 0f, 0f), Path.Direction.CW)
                pBarra.color = colorBarra
                pBarra.alpha = if (i == seleccion || seleccion < 0) 255 else 140
                canvas.drawPath(path, pBarra)
            }
            pEtiqueta.isFakeBoldText = i == seleccion
            pEtiqueta.color = if (i == seleccion) colorTexto else colorTexto2
            canvas.drawText(b.etiqueta, cx, height - 4 * dp, pEtiqueta)
            if (i == seleccion) {
                val y = max(tope - 4 * dp, base - alto - 6 * dp)
                // Evitar que el texto se salga por los costados
                val mitad = pValor.measureText(b.textoValor) / 2
                val x = cx.coerceIn(mitad, width - mitad)
                canvas.drawText(b.textoValor, x, y, pValor)
            }
        }
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (barras.isEmpty()) return false
        if (event.action == MotionEvent.ACTION_DOWN || event.action == MotionEvent.ACTION_MOVE) {
            parent?.requestDisallowInterceptTouchEvent(event.action == MotionEvent.ACTION_MOVE)
            val i = (event.x / (width.toFloat() / barras.size)).toInt().coerceIn(0, barras.lastIndex)
            if (i != seleccion) { seleccion = i; invalidate() }
            return true
        }
        if (event.action == MotionEvent.ACTION_UP) performClick()
        return true
    }

    override fun performClick(): Boolean = super.performClick()
}
