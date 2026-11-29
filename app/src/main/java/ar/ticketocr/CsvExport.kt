package ar.ticketocr

import android.content.Intent
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.FileProvider
import ar.ticketocr.databinding.DialogExportBinding
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import java.io.File
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter

/**
 * Flujo de generación del CSV: elegir período → confirmar si se marcan como informados → compartir.
 * Siempre toma solo los gastos no informados.
 */
class CsvExport(private val activity: AppCompatActivity, private val onCambio: () -> Unit) {

    private val db = GastosDb.get(activity)

    fun iniciar() {
        val simbolos = db.simbolos()
        val fijos = listOf(Periodo.Todos, Periodo.UltimosDias(7), Periodo.UltimosDias(30), Periodo.EsteMes, Periodo.MesAnterior)
        val etiquetas = fijos.map { it.etiqueta } + "Elegir fechas…"
        var actual: Periodo = Periodo.Todos

        val v = DialogExportBinding.inflate(activity.layoutInflater)
        v.ddPeriodo.opciones(etiquetas)
        v.ddPeriodo.setText(actual.etiqueta, false)

        val dialog = MaterialAlertDialogBuilder(activity)
            .setTitle("Generar CSV")
            .setIcon(R.drawable.ic_share)
            .setView(v.root)
            .setPositiveButton("Continuar", null)
            .setNegativeButton("Cancelar", null)
            .create()

        fun seleccion(): List<Gasto> {
            val (desde, hasta) = actual.limites(LocalDate.now())
            return db.pendientesEntre(desde, hasta)
        }

        fun refrescar() {
            val gs = seleccion()
            v.resumen.text = if (gs.isEmpty()) {
                "No hay gastos sin informar en este período."
            } else {
                "${gs.size} gasto(s) sin informar\n" + gs.groupBy { it.moneda }
                    .map { (m, l) -> Fmt.monto(l.sumOf { it.total }, m, simbolos) }.joinToString("\n")
            }
            dialog.getButton(AlertDialog.BUTTON_POSITIVE)?.isEnabled = gs.isNotEmpty()
        }

        v.ddPeriodo.setOnItemClickListener { _, _, pos, _ ->
            if (pos < fijos.size) {
                actual = fijos[pos]
                refrescar()
            } else {
                val picker = rangoPicker("Período a exportar")
                picker.addOnPositiveButtonClickListener { sel ->
                    actual = Periodo.Rango(sel.first.utcLocalDate(), sel.second.utcLocalDate())
                    v.ddPeriodo.setText(actual.etiqueta, false)
                    refrescar()
                }
                picker.addOnDismissListener { v.ddPeriodo.setText(actual.etiqueta, false) }
                picker.show(activity.supportFragmentManager, "rango")
            }
        }

        dialog.setOnShowListener {
            refrescar()
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                val gs = seleccion()
                if (gs.isEmpty()) return@setOnClickListener
                dialog.dismiss()
                preguntarMarcar(gs)
            }
        }
        dialog.show()
    }

    private fun preguntarMarcar(gs: List<Gasto>) {
        MaterialAlertDialogBuilder(activity)
            .setTitle("¿Registrar como informados?")
            .setMessage(
                "Se van a exportar ${gs.size} gasto(s).\n\n" +
                    "Si los marcás como informados no se van a incluir en los próximos CSV. " +
                    "Podés cambiarlo después desde cada gasto."
            )
            .setPositiveButton("Sí, marcar") { _, _ -> generar(gs, true) }
            .setNegativeButton("No, solo generar") { _, _ -> generar(gs, false) }
            .setNeutralButton("Cancelar", null)
            .show()
    }

    private fun generar(gs: List<Gasto>, marcar: Boolean) {
        val dir = File(activity.cacheDir, "photos").apply { mkdirs() }
        dir.listFiles { f -> f.name.endsWith(".csv") }?.forEach { it.delete() }
        val nombre = "gastos_" + LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMdd_HHmmss")) + ".csv"
        val file = File(dir, nombre)
        try {
            file.writeText("\uFEFF" + Csv.generar(gs))
        } catch (e: Exception) {
            Toast.makeText(activity, "No se pudo generar el CSV: ${e.message}", Toast.LENGTH_LONG).show()
            return
        }
        if (marcar) db.marcarInformados(gs.map { it.id }, true)
        onCambio()
        Toast.makeText(
            activity,
            "${gs.size} gasto(s) exportados" + if (marcar) " y marcados como informados" else "",
            Toast.LENGTH_SHORT,
        ).show()

        val uri = FileProvider.getUriForFile(activity, "${activity.packageName}.fileprovider", file)
        activity.startActivity(
            Intent.createChooser(
                Intent(Intent.ACTION_SEND).apply {
                    type = "text/csv"
                    putExtra(Intent.EXTRA_STREAM, uri)
                    putExtra(Intent.EXTRA_SUBJECT, nombre)
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }, "Compartir CSV"
            )
        )
    }
}
