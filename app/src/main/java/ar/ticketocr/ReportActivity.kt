package ar.ticketocr

import android.graphics.Typeface
import android.os.Bundle
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.widget.TableRow
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import ar.ticketocr.databinding.ActivityReportBinding
import com.google.android.material.color.MaterialColors
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

/** Tabla de totales por día y forma de pago, con vistas alternativas de 7 o 30 días. */
class ReportActivity : AppCompatActivity() {

    companion object {
        const val EXTRA_DIAS = "dias"
    }

    private lateinit var b: ActivityReportBinding
    private lateinit var db: GastosDb
    private val diaFmt = DateTimeFormatter.ofPattern("EEE dd/MM", Locale("es", "AR"))
    private var moneda = Monedas.ARS

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        b = ActivityReportBinding.inflate(layoutInflater)
        setContentView(b.root)
        b.toolbar.setNavigationOnClickListener { finish() }
        db = GastosDb.get(this)
        moneda = savedInstanceState?.getString("moneda") ?: Monedas.ARS

        if (savedInstanceState == null) {
            b.toggleDias.check(if (intent.getIntExtra(EXTRA_DIAS, 7) == 30) R.id.btn30 else R.id.btn7)
        }
        b.toggleDias.addOnButtonCheckedListener { _, _, checked -> if (checked) render() }
        armarChipsMoneda()
    }

    override fun onResume() {
        super.onResume()
        render()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putString("moneda", moneda)
    }

    /** Un chip por moneda configurada o usada en algún gasto (los totales no se mezclan). */
    private fun armarChipsMoneda() {
        val codigos = (db.monedas().map { it.codigo } + db.todos().map { it.moneda }).distinct()
        b.chipsMoneda.removeAllViews()
        b.chipsMoneda.visibility = if (codigos.size > 1) View.VISIBLE else View.GONE
        codigos.forEach { c ->
            b.chipsMoneda.addView(b.chipsMoneda.chipFiltro().apply {
                id = View.generateViewId()
                text = c
                isChecked = c == moneda
                setOnCheckedChangeListener { _, checked -> if (checked) { moneda = c; render() } }
            })
        }
    }

    private fun render() {
        val dias = if (b.toggleDias.checkedButtonId == R.id.btn30) 30 else 7
        val hoy = LocalDate.now()
        val simbolos = db.simbolos()
        val t = TablaTotales.armar(db.entre(hoy.minusDays(dias - 1L), hoy), hoy, dias, moneda, db.formasPago())

        b.resumenTitulo.text = "Últimos $dias días · ${t.cantidad} gasto(s)"
        b.resumenTotal.text = Fmt.monto(t.total, moneda, simbolos)

        b.tabla.removeAllViews()
        b.cardTabla.visibility = if (t.cantidad == 0) View.GONE else View.VISIBLE
        if (t.cantidad == 0) {
            b.resumenTitulo.text = "Sin gastos en $moneda en los últimos $dias días"
            return
        }

        val cText = MaterialColors.getColor(b.tabla, com.google.android.material.R.attr.colorOnSurface)
        val cText2 = MaterialColors.getColor(b.tabla, com.google.android.material.R.attr.colorOnSurfaceVariant)
        val cHeader = MaterialColors.getColor(b.tabla, com.google.android.material.R.attr.colorSurfaceContainerHigh)
        val cZebra = MaterialColors.getColor(b.tabla, com.google.android.material.R.attr.colorSurfaceContainerLow)

        fun celda(texto: String, negrita: Boolean = false, izq: Boolean = false, tenue: Boolean = false) =
            TextView(this).apply {
                text = texto
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
                gravity = if (izq) Gravity.START else Gravity.END
                setPadding(dp(12), dp(10), dp(12), dp(10))
                setTextColor(if (tenue) cText2 else cText)
                if (negrita) setTypeface(typeface, Typeface.BOLD)
                // Cifras tabulares para que las columnas alineen
                fontFeatureSettings = "tnum"
            }
        fun fila(celdas: List<TextView>, fondo: Int? = null) = TableRow(this).apply {
            fondo?.let { setBackgroundColor(it) }
            celdas.forEach { addView(it) }
        }
        fun monto(v: Double?) = if (v == null || v == 0.0) "–" else Fmt.importe(v)

        b.tabla.addView(
            fila(
                listOf(celda("Día", negrita = true, izq = true)) +
                    t.formas.map { celda(it, negrita = true) } + celda("Total", negrita = true),
                cHeader,
            )
        )
        t.dias.forEachIndexed { i, d ->
            val vacio = (t.porDia[d] ?: 0.0) == 0.0
            b.tabla.addView(
                fila(
                    listOf(celda(d.format(diaFmt).replaceFirstChar { it.uppercase() }, izq = true, tenue = vacio)) +
                        t.formas.map { celda(monto(t.celdas[d to it]), tenue = t.celdas[d to it] == null) } +
                        celda(monto(t.porDia[d]), negrita = !vacio, tenue = vacio),
                    if (i % 2 == 1) cZebra else null,
                )
            )
        }
        b.tabla.addView(
            fila(
                listOf(celda("Total", negrita = true, izq = true)) +
                    t.formas.map { celda(monto(t.porForma[it]), negrita = true) } +
                    celda(monto(t.total), negrita = true),
                cHeader,
            )
        )
    }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
}
