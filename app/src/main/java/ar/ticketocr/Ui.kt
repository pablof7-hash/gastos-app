package ar.ticketocr

import android.content.Context
import android.widget.ArrayAdapter
import android.widget.AutoCompleteTextView
import android.widget.Filter
import com.google.android.material.datepicker.MaterialDatePicker
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset

/**
 * Adapter para los combos (ExposedDropdownMenu) que no filtra por el texto actual:
 * sin esto, después de elegir un valor el desplegable muestra solo ese valor.
 */
class SinFiltroAdapter(context: Context, private val items: List<String>) :
    ArrayAdapter<String>(context, android.R.layout.simple_list_item_1, items) {
    override fun getFilter(): Filter = object : Filter() {
        override fun performFiltering(c: CharSequence?) = FilterResults().apply { values = items; count = items.size }
        override fun publishResults(c: CharSequence?, r: FilterResults?) = notifyDataSetChanged()
    }
}

/** Chip de selección (estilo Filter de Material 3). */
fun android.view.ViewGroup.chipFiltro(): com.google.android.material.chip.Chip =
    android.view.LayoutInflater.from(context).inflate(R.layout.chip_filtro, this, false)
        as com.google.android.material.chip.Chip

fun AutoCompleteTextView.opciones(items: List<String>) = setAdapter(SinFiltroAdapter(context, items))

/** MaterialDatePicker trabaja en milisegundos UTC. */
fun LocalDate.utcMillis(): Long = atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
fun Long.utcLocalDate(): LocalDate = Instant.ofEpochMilli(this).atZone(ZoneOffset.UTC).toLocalDate()

fun rangoPicker(titulo: String): MaterialDatePicker<androidx.core.util.Pair<Long, Long>> =
    MaterialDatePicker.Builder.dateRangePicker().setTitleText(titulo).build()
