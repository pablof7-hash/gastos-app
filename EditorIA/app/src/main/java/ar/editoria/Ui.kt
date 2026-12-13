package ar.editoria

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

val BG = Color.parseColor("#0B0D12")
val SF = Color.parseColor("#151922")
val SF2 = Color.parseColor("#1E2330")
val BD = Color.parseColor("#2A3040")
val TX = Color.parseColor("#F1F3F8")
val MU = Color.parseColor("#9CA5B8")
val VIOLETA = Color.parseColor("#8B5CF6")
val CIAN = Color.parseColor("#22D3EE")
val VERDE = Color.parseColor("#4ADE80")
val ROJO = Color.parseColor("#F87171")
val AMBAR = Color.parseColor("#FBBF24")
const val MATCH = ViewGroup.LayoutParams.MATCH_PARENT
const val WRAP = ViewGroup.LayoutParams.WRAP_CONTENT

fun Context.dp(v: Int): Int = (v * resources.displayMetrics.density + 0.5f).toInt()

fun Context.fondo(color: Int, radio: Int, borde: Int = 0): GradientDrawable = GradientDrawable().apply {
    setColor(color)
    cornerRadius = dp(radio).toFloat()
    if (borde != 0) setStroke(dp(1), borde)
}

fun Context.degradado(radio: Int): GradientDrawable = GradientDrawable(
    GradientDrawable.Orientation.LEFT_RIGHT, intArrayOf(VIOLETA, Color.parseColor("#4F8CF7"), CIAN)
).apply { cornerRadius = dp(radio).toFloat() }

fun Context.ripple(d: Drawable): Drawable = RippleDrawable(ColorStateList.valueOf(0x33FFFFFF), d, null)

fun Context.texto(t: CharSequence, sp: Float, color: Int = TX, negrita: Boolean = false): TextView =
    TextView(this).apply {
        text = t
        setTextSize(TypedValue.COMPLEX_UNIT_SP, sp)
        setTextColor(color)
        typeface = Typeface.create(Typeface.SANS_SERIF, if (negrita) Typeface.BOLD else Typeface.NORMAL)
    }

fun Context.botonIcono(res: Int, desc: String, alClick: () -> Unit): ImageButton = ImageButton(this).apply {
    background = ripple(fondo(SF, 14, BD))
    setImageResource(res)
    setColorFilter(TX)
    contentDescription = desc
    layoutParams = LinearLayout.LayoutParams(dp(44), dp(44))
    setOnClickListener { alClick() }
}

/** Botón con texto (y ícono opcional). [primario] = relleno con el degradado de la app. */
fun Context.boton(t: String, primario: Boolean, icono: Int = 0, alClick: () -> Unit): LinearLayout = LinearLayout(this).apply {
    orientation = LinearLayout.HORIZONTAL
    gravity = Gravity.CENTER
    setPadding(dp(16), dp(12), dp(16), dp(12))
    minimumHeight = dp(48)
    background = ripple(if (primario) degradado(14) else fondo(SF2, 14, BD))
    val color = if (primario) Color.WHITE else TX
    if (icono != 0) addView(ImageView(context).apply {
        setImageResource(icono); setColorFilter(color)
        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
    }, LinearLayout.LayoutParams(dp(20), dp(20)).apply { marginEnd = dp(8) })
    addView(texto(t, 15f, color, true).apply { tag = "t" })
    isClickable = true
    contentDescription = t
    setOnClickListener { alClick() }
}

fun LinearLayout.agregar(v: View, ancho: Int = MATCH, alto: Int = WRAP, peso: Float = 0f, l: Int = 0, t: Int = 0, r: Int = 0, b: Int = 0) {
    val d = context.resources.displayMetrics.density
    addView(v, LinearLayout.LayoutParams(ancho, alto, peso).apply { setMargins((l * d).toInt(), (t * d).toInt(), (r * d).toInt(), (b * d).toInt()) })
}

/** Chip seleccionable. */
fun Context.chip(t: String, activo: Boolean, alClick: () -> Unit): TextView = texto(t, 13f, if (activo) Color.WHITE else MU, activo).apply {
    setPadding(dp(12), dp(7), dp(12), dp(7))
    background = if (activo) degradado(20) else fondo(SF2, 20, BD)
    isClickable = true
    setOnClickListener { alClick() }
}
