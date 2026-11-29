package ar.ticketocr

import android.content.Intent
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.appcompat.app.AppCompatActivity
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import ar.ticketocr.databinding.FragmentGastosBinding

class GastosFragment : FragmentoRefrescable() {

    private var _b: FragmentGastosBinding? = null
    private val b get() = _b!!
    private val adapter = GastosAdapter { MainActivity.abrirGasto(requireContext(), it.id) }

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, s: Bundle?): View {
        _b = FragmentGastosBinding.inflate(inflater, container, false)
        return b.root
    }

    override fun onViewCreated(view: View, s: Bundle?) {
        b.lista.layoutManager = LinearLayoutManager(requireContext())
        b.lista.adapter = adapter
        b.chips.setOnCheckedStateChangeListener { _, _ -> refrescar() }
        b.fab.setOnClickListener { MainActivity.escanear(requireContext()) }
        b.toolbar.setOnMenuItemClickListener {
            when (it.itemId) {
                R.id.accCsv -> CsvExport(requireActivity() as AppCompatActivity) { refrescar() }.iniciar()
                R.id.accReporte -> startActivity(Intent(requireContext(), ReportActivity::class.java))
            }
            true
        }
        b.lista.addOnScrollListener(object : RecyclerView.OnScrollListener() {
            override fun onScrolled(rv: RecyclerView, dx: Int, dy: Int) {
                if (dy > 8) b.fab.hide() else if (dy < -8) b.fab.show()
            }
        })
    }

    override fun onDestroyView() {
        super.onDestroyView()
        b.lista.adapter = null
        _b = null
    }

    override fun refrescar() {
        val b = _b ?: return
        val db = GastosDb.get(requireContext())
        val simbolos = db.simbolos()
        val todos = db.todos()
        val lista = when (b.chips.checkedChipId) {
            R.id.chipPendientes -> todos.filter { !it.informado }
            R.id.chipInformados -> todos.filter { it.informado }
            else -> todos
        }
        adapter.simbolos = simbolos
        adapter.submitList(lista)

        b.resumen.text = if (lista.isEmpty()) "" else "${lista.size} gasto(s) · " +
            lista.groupBy { it.moneda }.entries.sortedBy { it.key != Monedas.ARS }
                .joinToString(" · ") { (m, l) -> Fmt.monto(l.sumOf { it.total }, m, simbolos) }
        b.vacio.visibility = if (lista.isEmpty()) View.VISIBLE else View.GONE
        b.vacio.text = when {
            todos.isEmpty() -> "Todavía no hay gastos.\nEscaneá un ticket con el botón de la cámara."
            b.chips.checkedChipId == R.id.chipPendientes -> "No hay gastos sin informar."
            else -> "No hay gastos informados."
        }
    }
}
