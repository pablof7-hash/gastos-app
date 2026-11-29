package ar.ticketocr

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.text.TextUtils
import android.text.TextPaint
import android.util.AttributeSet
import android.view.View
import com.google.android.material.color.MaterialColors
import kotlin.math.max
import kotlin.math.min

/**
 * Barras horizontales de una sola serie: etiqueta a la izquierda, barra anclada a la izquierda
 * con punta redondeada de 4dp, y el total al final de la barra. Un solo color: la tarjeta
 * nombra la serie. La cantidad de filas sale de los datos.
 */
class HBarChartView @JvmOverloads constructor(context: Context, attrs: AttributeSet? = null) : View(context, attrs) {

    data class Fila(val etiqueta: String, val valor: Double, val textoValor: String)

    private var filas: List<Fila> = emptyList()

    private val dp = resources.displayMetrics.density
    private val altoFila = 40 * dp
    private val grosor = 16 * dp
    private val radio = 4 * dp
    private val separacion = 12 * dp

    private val pBarra = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = MaterialColors.getColor(this@HBarChartView, com.google.android.material.R.attr.colorPrimary)
    }
    private val pPista = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = MaterialColors.getColor(this@HBarChartView, com.google.android.material.R.attr.colorSurfaceContainerHighest)
    }
    private val pEtiqueta = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        textSize = 14 * dp
        color = MaterialColors.getColor(this@HBarChartView, com.google.android.material.R.attr.colorOnSurface)
    }
    private val pValor = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        textSize = 13 * dp
        isFakeBoldText = true
        color = MaterialColors.getColor(this@HBarChartView, com.google.android.material.R.attr.colorOnSurface)
        fontFeatureSettings = "tnum"
        textAlign = Paint.Align.RIGHT
    }
    private val path = Path()
    private val rect = RectF()

    fun setDatos(datos: List<Fila>) {
        filas = datos
        contentDescription = datos.joinToString(", ") { "${it.etiqueta}: ${it.textoValor}" }
        requestLayout()
        invalidate()
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val w = MeasureSpec.getSize(widthMeasureSpec)
        setMeasuredDimension(w, (filas.size * altoFila).toInt())
    }

    override fun onDraw(canvas: Canvas) {
        if (filas.isEmpty()) return
        val maximo = filas.maxOf { it.valor }.takeIf { it > 0 } ?: 1.0
        // Columna de etiquetas: lo que ocupe la más larga, hasta el 38% del ancho
        val anchoEtiquetas = min(filas.maxOf { pEtiqueta.measureText(it.etiqueta) }, width * 0.38f)
        val anchoValores = filas.maxOf { pValor.measureText(it.textoValor) }
        val x0 = anchoEtiquetas + separacion
        val anchoMax = max(1f, width - x0 - separacion - anchoValores)

        filas.forEachIndexed { i, f ->
            val cy = altoFila * i + altoFila / 2
            val etiqueta = TextUtils.ellipsize(f.etiqueta, pEtiqueta, anchoEtiquetas, TextUtils.TruncateAt.END)
            canvas.drawText(etiqueta, 0, etiqueta.length, 0f, cy + pEtiqueta.textSize * 0.35f, pEtiqueta)

            // Pista tenue del ancho total, y la barra encima
            rect.set(x0, cy - grosor / 2, x0 + anchoMax, cy + grosor / 2)
            canvas.drawRoundRect(rect, radio, radio, pPista)
            val largo = max(radio * 2, (anchoMax * (f.valor / maximo)).toFloat())
            rect.set(x0, cy - grosor / 2, x0 + largo, cy + grosor / 2)
            path.reset()
            // Solo el extremo derecho redondeado: la barra queda anclada a la izquierda
            path.addRoundRect(rect, floatArrayOf(0f, 0f, radio, radio, radio, radio, 0f, 0f), Path.Direction.CW)
            canvas.drawPath(path, pBarra)

            canvas.drawText(f.textoValor, width.toFloat(), cy + pValor.textSize * 0.35f, pValor)
        }
    }
}
