package ar.ticketocr

import android.content.Intent
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.appcompat.app.AppCompatActivity
import ar.ticketocr.databinding.FragmentDashboardBinding
import ar.ticketocr.databinding.ItemGastoBinding
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

class DashboardFragment : FragmentoRefrescable() {

    private var _b: FragmentDashboardBinding? = null
    private val b get() = _b!!
    private val ar = Locale("es", "AR")
    private var monedaFormas = Monedas.ARS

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
        b.cardFormas.setOnClickListener {
            startActivity(Intent(requireContext(), ReportActivity::class.java).putExtra(ReportActivity.EXTRA_DIAS, 30))
        }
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

        // Últimos 30 días por forma de pago: las filas salen de los datos
        val monedasConDatos = r.formasPorMoneda.keys.sortedWith(compareBy({ it != Monedas.ARS }, { it }))
        if (monedaFormas !in monedasConDatos) monedaFormas = monedasConDatos.firstOrNull() ?: Monedas.ARS
        b.chipsMonedaFormas.removeAllViews()
        b.chipsMonedaFormas.visibility = if (monedasConDatos.size > 1) View.VISIBLE else View.GONE
        if (monedasConDatos.size > 1) monedasConDatos.forEach { m ->
            b.chipsMonedaFormas.addView(b.chipsMonedaFormas.chipFiltro().apply {
                id = View.generateViewId()
                text = m
                isChecked = m == monedaFormas
                setOnCheckedChangeListener { _, checked -> if (checked && monedaFormas != m) { monedaFormas = m; b.root.post { refrescar() } } }
            })
        }
        val formas = r.formasPorMoneda[monedaFormas].orEmpty()
        b.formasVacio.visibility = if (formas.isEmpty()) View.VISIBLE else View.GONE
        b.graficoFormas.visibility = if (formas.isEmpty()) View.GONE else View.VISIBLE
        b.formasTotal.text = if (formas.isEmpty()) "" else
            "Total ${Fmt.monto(formas.sumOf { it.second }, monedaFormas, simbolos)}"
        b.graficoFormas.setDatos(formas.map { (f, v) -> HBarChartView.Fila(f, v, Fmt.monto(v, monedaFormas, simbolos)) })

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

}
