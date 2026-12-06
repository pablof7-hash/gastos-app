package ar.noticiasrss

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.text.Html
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.style.URLSpan
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.ViewOutlineProvider
import android.widget.FrameLayout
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
val AC = Color.parseColor("#FF7A59")
val AC_TX = Color.parseColor("#1A0E0A")
const val MATCH = ViewGroup.LayoutParams.MATCH_PARENT
const val WRAP = ViewGroup.LayoutParams.WRAP_CONTENT

fun Context.dp(v: Int): Int = (v * resources.displayMetrics.density + 0.5f).toInt()

fun Context.fondo(color: Int, radio: Int, borde: Int = 0): GradientDrawable = GradientDrawable().apply {
    setColor(color)
    cornerRadius = dp(radio).toFloat()
    if (borde != 0) setStroke(dp(1), borde)
}

fun Context.ripple(d: Drawable): Drawable = RippleDrawable(ColorStateList.valueOf(0x33FFFFFF), d, null)

fun Context.texto(t: CharSequence, sp: Float, color: Int = TX, negrita: Boolean = false, serif: Boolean = false): TextView =
    TextView(this).apply {
        text = t
        setTextSize(TypedValue.COMPLEX_UNIT_SP, sp)
        setTextColor(color)
        typeface = Typeface.create(if (serif) Typeface.SERIF else Typeface.SANS_SERIF, if (negrita) Typeface.BOLD else Typeface.NORMAL)
    }

fun Context.botonIcono(res: Int, desc: String, alClick: () -> Unit): ImageButton = ImageButton(this).apply {
    background = ripple(fondo(SF, 12, BD))
    setImageResource(res)
    setColorFilter(TX)
    contentDescription = desc
    layoutParams = LinearLayout.LayoutParams(dp(44), dp(44))
    setOnClickListener { alClick() }
}

fun Context.icono(res: Int, color: Int, tam: Int = 18): ImageView = ImageView(this).apply {
    setImageResource(res)
    setColorFilter(color)
    importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
    layoutParams = LinearLayout.LayoutParams(dp(tam), dp(tam))
}

fun LinearLayout.agregar(v: View, ancho: Int = MATCH, alto: Int = WRAP, peso: Float = 0f, l: Int = 0, t: Int = 0, r: Int = 0, b: Int = 0) {
    val d = context.resources.displayMetrics.density
    addView(v, LinearLayout.LayoutParams(ancho, alto, peso).apply { setMargins((l * d).toInt(), (t * d).toInt(), (r * d).toInt(), (b * d).toInt()) })
}

/** Encabezado de las pantallas: botón volver opcional, título serif y subtítulo. */
fun Context.encabezado(titulo: String, sub: String): LinearLayout = LinearLayout(this).apply {
    orientation = LinearLayout.VERTICAL
    setPadding(dp(20), dp(24), dp(20), dp(12))
    agregar(texto(sub, 13f, MU))
    agregar(texto(titulo, 32f, TX, true, true), t = 2)
}

class BanderaView(ctx: Context, private val code: String, private val anchoDp: Int) : View(ctx) {
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val clip = Path()
    init { contentDescription = null; importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO }

    override fun onMeasure(w: Int, h: Int) = setMeasuredDimension(context.dp(anchoDp), context.dp(anchoDp * 2 / 3))

    private fun r(x: Float, y: Float, w: Float, h: Float, color: Int, c: Canvas) {
        p.style = Paint.Style.FILL; p.color = color; c.drawRect(x, y, x + w, y + h, p)
    }

    override fun onDraw(c: Canvas) {
        val w = width.toFloat(); val h = height.toFloat()
        clip.reset(); clip.addRoundRect(RectF(0f, 0f, w, h), w * 0.1f, w * 0.1f, Path.Direction.CW)
        c.save(); c.clipPath(clip); c.scale(w / 30f, h / 20f)
        when (code) {
            "ar" -> {
                r(0f, 0f, 30f, 20f, Color.WHITE, c); r(0f, 0f, 30f, 6.7f, 0xFF74ACDF.toInt(), c); r(0f, 13.3f, 30f, 6.7f, 0xFF74ACDF.toInt(), c)
                p.color = 0xFFF6B40E.toInt(); c.drawCircle(15f, 10f, 2.2f, p)
            }
            "us" -> {
                r(0f, 0f, 30f, 20f, Color.WHITE, c)
                for (i in 0 until 13 step 2) r(0f, i * 20f / 13f, 30f, 20f / 13f, 0xFFB22234.toInt(), c)
                r(0f, 0f, 13f, 10.8f, 0xFF3C3B6E.toInt(), c)
            }
            "gb" -> {
                r(0f, 0f, 30f, 20f, 0xFF012169.toInt(), c)
                p.style = Paint.Style.STROKE
                p.color = Color.WHITE; p.strokeWidth = 4f; c.drawLine(0f, 0f, 30f, 20f, p); c.drawLine(30f, 0f, 0f, 20f, p)
                p.color = 0xFFC8102E.toInt(); p.strokeWidth = 1.6f; c.drawLine(0f, 0f, 30f, 20f, p); c.drawLine(30f, 0f, 0f, 20f, p)
                p.color = Color.WHITE; p.strokeWidth = 6f; c.drawLine(15f, 0f, 15f, 20f, p); c.drawLine(0f, 10f, 30f, 10f, p)
                p.color = 0xFFC8102E.toInt(); p.strokeWidth = 3.4f; c.drawLine(15f, 0f, 15f, 20f, p); c.drawLine(0f, 10f, 30f, 10f, p)
                p.style = Paint.Style.FILL
            }
            "fr" -> { r(0f, 0f, 10f, 20f, 0xFF0055A4.toInt(), c); r(10f, 0f, 10f, 20f, Color.WHITE, c); r(20f, 0f, 10f, 20f, 0xFFEF4135.toInt(), c) }
            "es" -> { r(0f, 0f, 30f, 20f, 0xFFAA151B.toInt(), c); r(0f, 5f, 30f, 10f, 0xFFF1BF00.toInt(), c) }
        }
        c.restore()
    }
}

fun Context.bandera(code: String, anchoDp: Int): BanderaView = BanderaView(this, code, anchoDp)

/** Cuadro con el logo del medio: monograma hasta que llega el ícono del sitio. */
class LogoView(ctx: Context, private val tam: Int) : FrameLayout(ctx) {
    private val mono = ctx.texto("", if (tam >= 40) 16f else 12f, TX, true, true).apply { gravity = Gravity.CENTER }
    private val img = ImageView(ctx).apply { scaleType = ImageView.ScaleType.FIT_CENTER; visibility = GONE; setPadding(ctx.dp(tam / 6), ctx.dp(tam / 6), ctx.dp(tam / 6), ctx.dp(tam / 6)) }
    init {
        layoutParams = LinearLayout.LayoutParams(ctx.dp(tam), ctx.dp(tam))
        addView(mono, LayoutParams(MATCH, MATCH))
        addView(img, LayoutParams(MATCH, MATCH))
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
    }
    fun mostrar(m: Medio) {
        mono.text = m.mono
        img.visibility = GONE
        background = context.fondo(SF2, 10)
        val f = java.io.File(context.cacheDir, "logos/${m.dominio}.png")
        Imagenes.cargar(img, "https://www.google.com/s2/favicons?domain=${m.dominio}&sz=128", context.dp(tam), f) {
            background = context.fondo(0xFFEEF0F4.toInt(), 10)
            mono.text = ""
            img.visibility = VISIBLE
        }
    }
}

/** Imagen con esquinas redondeadas y recorte centrado. */
fun Context.imagenRedonda(radio: Int): ImageView = ImageView(this).apply {
    scaleType = ImageView.ScaleType.CENTER_CROP
    background = fondo(SF2, radio)
    outlineProvider = ViewOutlineProvider.BACKGROUND
    clipToOutline = true
    importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
}

object Texto {
    private val BLOQUES = Regex("<(script|style|figure|iframe|figcaption)[^>]*>.*?</\\1>|<img[^>]*>", setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE))
    private val ESPACIOS = Regex("\\s+")

    fun spanned(html: String): Spanned {
        val s = SpannableStringBuilder(Html.fromHtml(html.replace(BLOQUES, ""), Html.FROM_HTML_MODE_COMPACT))
        for (u in s.getSpans(0, s.length, URLSpan::class.java)) s.removeSpan(u)
        while (s.isNotEmpty() && s[s.length - 1].isWhitespace()) s.delete(s.length - 1, s.length)
        return s
    }

    fun plano(html: String): String = spanned(html).toString().replace('￼', ' ').replace(ESPACIOS, " ").trim()

    fun hace(ms: Long): String {
        if (ms <= 0L) return ""
        val m = (System.currentTimeMillis() - ms) / 60000
        return when {
            m < 1 -> "ahora"
            m < 60 -> "hace $m min"
            m < 1440 -> "hace ${m / 60} h"
            m < 10080 -> "hace ${m / 1440} d"
            else -> java.text.SimpleDateFormat("dd/MM/yyyy", java.util.Locale("es", "AR")).format(java.util.Date(ms))
        }
    }
}
