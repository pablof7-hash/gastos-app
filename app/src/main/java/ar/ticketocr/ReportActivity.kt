package ar.ticketocr

import android.graphics.Typeface
import android.os.Bundle
import android.util.TypedValue
import android.view.Gravity
import android.widget.TableRow
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import ar.ticketocr.databinding.ActivityReportBinding
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

/** Tabla de totales por día y forma de pago, últimos 7 o 30 días. */
class ReportActivity : AppCompatActivity() {

    private lateinit var b: ActivityReportBinding
    private lateinit var db: GastosDb
    private val diaFmt = DateTimeFormatter.ofPattern("EEE dd/MM", Locale("es", "AR"))

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        b = ActivityReportBinding.inflate(layoutInflater)
        setContentView(b.root)
        b.toolbar.setNavigationIcon(androidx.appcompat.R.drawable.abc_ic_ab_back_material)
        b.toolbar.setNavigationOnClickListener { finish() }
        db = GastosDb.get(this)

        if (savedInstanceState == null) {
            b.toggleDias.check(R.id.btn7)
            b.toggleMoneda.check(R.id.btnArs)
        }
        b.toggleDias.addOnButtonCheckedListener { _, _, checked -> if (checked) render() }
        b.toggleMoneda.addOnButtonCheckedListener { _, _, checked -> if (checked) render() }
    }

    override fun onResume() {
        super.onResume()
        render()
    }

    private fun render() {
        val dias = if (b.toggleDias.checkedButtonId == R.id.btn30) 30 else 7
        val moneda = if (b.toggleMoneda.checkedButtonId == R.id.btnUsd) Monedas.USD else Monedas.ARS
        val hoy = LocalDate.now()
        val t = TablaTotales.armar(
            db.entre(hoy.minusDays(dias - 1L), hoy), hoy, dias, moneda, db.formasPago()
        )

        b.resumen.text = if (t.cantidad == 0) {
            "Sin gastos en $moneda en los últimos $dias días."
        } else {
            "${t.cantidad} gasto(s) · Total $moneda ${Fmt.importe(t.total)}"
        }

        b.tabla.removeAllViews()
        if (t.cantidad == 0) return

        fun celda(texto: String, header: Boolean = false, izq: Boolean = false) = TextView(this).apply {
            text = texto
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            gravity = if (izq) Gravity.START else Gravity.END
            setPadding(dp(8), dp(6), dp(8), dp(6))
            if (header) setTypeface(typeface, Typeface.BOLD)
        }
        fun fila(celdas: List<TextView>, fondo: Int? = null) = TableRow(this).apply {
            fondo?.let { setBackgroundColor(it) }
            celdas.forEach { addView(it) }
        }
        fun monto(v: Double?) = if (v == null || v == 0.0) "–" else Fmt.importe(v)
        val gris = 0x14000000

        b.tabla.addView(
            fila(
                listOf(celda("Día", header = true, izq = true)) +
                    t.formas.map { celda(it, header = true) } +
                    celda("Total", header = true),
                gris,
            )
        )
        t.dias.forEachIndexed { i, d ->
            b.tabla.addView(
                fila(
                    listOf(celda(d.format(diaFmt), izq = true)) +
                        t.formas.map { celda(monto(t.celdas[d to it])) } +
                        celda(monto(t.porDia[d]), header = true),
                    if (i % 2 == 1) 0x08000000 else null,
                )
            )
        }
        b.tabla.addView(
            fila(
                listOf(celda("Total", header = true, izq = true)) +
                    t.formas.map { celda(monto(t.porForma[it]), header = true) } +
                    celda(monto(t.total), header = true),
                gris,
            )
        )
    }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
}
