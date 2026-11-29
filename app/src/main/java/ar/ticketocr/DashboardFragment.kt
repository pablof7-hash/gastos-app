package ar.ticketocr

import android.content.Intent
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import ar.ticketocr.databinding.FragmentDashboardBinding
import ar.ticketocr.databinding.ItemGastoBinding
import com.google.android.material.progressindicator.LinearProgressIndicator
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

class DashboardFragment : FragmentoRefrescable() {

    private var _b: FragmentDashboardBinding? = null
    private val b get() = _b!!
    private val ar = Locale("es", "AR")

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, s: Bundle?): View {
        _b = FragmentDashboardBinding.inflate(inflater, container, false)
        return b.root
    }

    override fun onViewCreated(view: View, s: Bundle?) {
        b.fabEscanear.setOnClickListener { MainActivity.escanear(requireContext()) }
        b.btnCsv.setOnClickListener { CsvExport(requireActivity() as AppCompatActivity) { refrescar() }.iniciar() }
        b.btnVerTodos.setOnClickListener { (activity as? MainActivity)?.irA(R.id.nav_gastos) }
        b.cardPendientes.setOnClickListener { (activity as? MainActivity)?.irA(R.id.nav_gastos) }
        b.cardHistorico.setOnClickListener { (activity as? MainActivity)?.irA(R.id.nav_gastos) }
        b.cardSemana.setOnClickListener { startActivity(Intent(requireContext(), ReportActivity::class.java)) }
        // El botón se achica al bajar y se extiende al volver arriba
        b.scroll.setOnScrollChangeListener { _: View, _: Int, y: Int, _: Int, oldY: Int ->
            if (y > oldY + 8) b.fabEscanear.shrink() else if (y < oldY - 8) b.fabEscanear.extend()
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _b = null
    }

    override fun refrescar() {
        val b = _b ?: return
        val db = GastosDb.get(requireContext())
        val simbolos = db.simbolos()
        val gastos = db.todos()
        val hoy = LocalDate.now()
        val r = Resumen.armar(gastos, hoy)
        fun montos(m: Map<String, Double>, sin: String = "") =
            if (m.isEmpty()) sin else ordenar(m).joinToString(" · ") { (mon, v) -> Fmt.monto(v, mon, simbolos) }

        b.toolbar.subtitle = hoy.format(DateTimeFormatter.ofPattern("EEEE d 'de' MMMM", ar)).replaceFirstChar { it.uppercase() }
        b.vacio.visibility = if (r.cantidad == 0) View.VISIBLE else View.GONE
        b.contenido.visibility = if (r.cantidad == 0) View.GONE else View.VISIBLE
        if (r.cantidad == 0) return

        // Total del mes (moneda principal grande, el resto abajo)
        b.mesTitulo.text = "Gastado en " + hoy.format(DateTimeFormatter.ofPattern("MMMM", ar))
        b.mesTotal.text = Fmt.monto(r.mesPorMoneda[Monedas.ARS] ?: 0.0, Monedas.ARS, simbolos)
        val otras = r.mesPorMoneda.filterKeys { it != Monedas.ARS }
        b.mesDetalle.text = "${r.mesCantidad} gasto(s)" + if (otras.isEmpty()) "" else " · " + montos(otras)

        b.pendCantidad.text = r.pendientesCantidad.toString()
        b.pendTotal.text = montos(r.pendientesPorMoneda, "Todo informado")
        b.histCantidad.text = r.cantidad.toString()
        b.histTotal.text = montos(r.totalPorMoneda)
        b.btnCsv.isEnabled = r.pendientesCantidad > 0
        b.btnCsv.text = if (r.pendientesCantidad > 0) "Generar CSV de ${r.pendientesCantidad} sin informar" else "No hay gastos sin informar"

        // Últimos 7 días
        val dia = DateTimeFormatter.ofPattern("EEEEE", ar)
        b.semanaTotal.text = "Total ${Fmt.monto(r.semana.sumOf { it.second }, Monedas.ARS, simbolos)}"
        b.grafico.setDatos(r.semana.map { (d, v) ->
            BarChartView.Barra(
                if (d == hoy) "Hoy" else d.format(dia).uppercase() + " " + d.dayOfMonth,
                v,
                if (v > 0) Fmt.monto(v, Monedas.ARS, simbolos) else "Sin gastos",
            )
        })

        // Mes por forma de pago: barras de proporción de un solo color
        b.listaFormas.removeAllViews()
        val maximo = r.mesPorForma.maxOfOrNull { it.second } ?: 0.0
        if (r.mesPorForma.isEmpty()) {
            b.listaFormas.addView(texto("Sin gastos en ${Monedas.ARS} este mes.", secundario = true))
        }
        for ((forma, v) in r.mesPorForma) {
            val fila = LinearLayout(requireContext()).apply {
                orientation = LinearLayout.HORIZONTAL
                setPadding(0, dp(10), 0, dp(2))
            }
            fila.addView(texto(forma), LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            fila.addView(texto(Fmt.monto(v, Monedas.ARS, simbolos), negrita = true))
            b.listaFormas.addView(fila)
            b.listaFormas.addView(LinearProgressIndicator(requireContext()).apply {
                max = 1000
                progress = if (maximo > 0) (v / maximo * 1000).toInt() else 0
                trackCornerRadius = dp(4)
                trackThickness = dp(8)
            })
        }

        // Últimos gastos
        b.listaRecientes.removeAllViews()
        gastos.take(4).forEach { g ->
            val item = ItemGastoBinding.inflate(layoutInflater, b.listaRecientes, false)
            item.mostrar(g, simbolos) { MainActivity.abrirGasto(requireContext(), it.id) }
            b.listaRecientes.addView(item.root)
        }
    }

    /** ARS primero, después el resto alfabético. */
    private fun ordenar(m: Map<String, Double>) =
        m.entries.sortedWith(compareBy({ it.key != Monedas.ARS }, { it.key })).map { it.key to it.value }

    private fun texto(s: String, negrita: Boolean = false, secundario: Boolean = false) =
        TextView(requireContext()).apply {
            text = s
            setTextAppearance(com.google.android.material.R.style.TextAppearance_Material3_BodyMedium)
            if (negrita) setTypeface(typeface, android.graphics.Typeface.BOLD)
            if (secundario) alpha = 0.7f
        }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
}
