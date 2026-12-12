package ar.multaspatente

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView

val BG = Color.parseColor("#0F1115")
val SF = Color.parseColor("#171B22")
val SF2 = Color.parseColor("#212733")
val BD = Color.parseColor("#262C37")
val TX = Color.parseColor("#ECEEF2")
val MU = Color.parseColor("#A3ABB9")
val AC = Color.parseColor("#4FC3F7")
val AC_TX = Color.parseColor("#07202C")
val VERDE = Color.parseColor("#4ADE80")
val ROJO = Color.parseColor("#F87171")
val AMBAR = Color.parseColor("#FBBF24")
val AZUL_PATENTE = Color.parseColor("#1F4FA3")
const val MATCH = ViewGroup.LayoutParams.MATCH_PARENT
const val WRAP = ViewGroup.LayoutParams.WRAP_CONTENT

fun Context.dp(v: Int): Int = (v * resources.displayMetrics.density + 0.5f).toInt()

fun Context.fondo(color: Int, radio: Int, borde: Int = 0): GradientDrawable = GradientDrawable().apply {
    setColor(color)
    cornerRadius = dp(radio).toFloat()
    if (borde != 0) setStroke(dp(1), borde)
}

fun Context.ripple(d: Drawable): Drawable = RippleDrawable(ColorStateList.valueOf(0x33FFFFFF), d, null)

fun Context.texto(t: CharSequence, sp: Float, color: Int = TX, negrita: Boolean = false, mono: Boolean = false): TextView =
    TextView(this).apply {
        text = t
        setTextSize(TypedValue.COMPLEX_UNIT_SP, sp)
        setTextColor(color)
        typeface = Typeface.create(if (mono) Typeface.MONOSPACE else Typeface.SANS_SERIF, if (negrita) Typeface.BOLD else Typeface.NORMAL)
    }

fun Context.botonIcono(res: Int, desc: String, alClick: () -> Unit): ImageButton = ImageButton(this).apply {
    background = ripple(fondo(SF, 12, BD))
    setImageResource(res)
    setColorFilter(TX)
    contentDescription = desc
    layoutParams = LinearLayout.LayoutParams(dp(44), dp(44))
    setOnClickListener { alClick() }
}

/** Botón con texto (y opcionalmente ícono). [primario] = relleno con el color de acento. */
fun Context.boton(t: String, primario: Boolean, icono: Int = 0, alClick: () -> Unit): LinearLayout = LinearLayout(this).apply {
    orientation = LinearLayout.HORIZONTAL
    gravity = Gravity.CENTER
    setPadding(dp(14), dp(10), dp(14), dp(10))
    minimumHeight = dp(44)
    background = ripple(if (primario) fondo(AC, 12) else fondo(SF, 12, BD))
    val color = if (primario) AC_TX else TX
    if (icono != 0) addView(ImageView(context).apply {
        setImageResource(icono); setColorFilter(color)
        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
    }, LinearLayout.LayoutParams(dp(20), dp(20)).apply { marginEnd = dp(8) })
    addView(texto(t, 15f, color, true))
    isClickable = true
    contentDescription = t
    setOnClickListener { alClick() }
}

fun LinearLayout.agregar(v: View, ancho: Int = MATCH, alto: Int = WRAP, peso: Float = 0f, l: Int = 0, t: Int = 0, r: Int = 0, b: Int = 0) {
    val d = context.resources.displayMetrics.density
    addView(v, LinearLayout.LayoutParams(ancho, alto, peso).apply { setMargins((l * d).toInt(), (t * d).toInt(), (r * d).toInt(), (b * d).toInt()) })
}

/** Patente dibujada al estilo Mercosur (franja azul + fondo blanco). */
fun Context.chapa(patente: String, sp: Float): LinearLayout = LinearLayout(this).apply {
    orientation = LinearLayout.VERTICAL
    background = fondo(Color.WHITE, 6, Color.parseColor("#0B0B0B"))
    clipToOutline = true
    outlineProvider = android.view.ViewOutlineProvider.BACKGROUND
    addView(texto("REPÚBLICA ARGENTINA", sp * 0.28f, Color.WHITE, true).apply {
        gravity = Gravity.CENTER; setBackgroundColor(AZUL_PATENTE); setPadding(dp(8), dp(1), dp(8), dp(1))
    }, LinearLayout.LayoutParams(MATCH, WRAP))
    addView(texto(Patente.formatear(patente), sp, Color.parseColor("#111111"), true, true).apply {
        gravity = Gravity.CENTER; setPadding(dp(12), 0, dp(12), dp(2)); letterSpacing = 0.06f
    }, LinearLayout.LayoutParams(MATCH, WRAP))
}
