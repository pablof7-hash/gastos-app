package ar.ticketocr

import android.content.res.ColorStateList
import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import ar.ticketocr.databinding.ItemGastoBinding
import java.time.format.DateTimeFormatter
import java.util.Locale

private val fechaLarga = DateTimeFormatter.ofPattern("EEE d MMM yyyy", Locale("es", "AR"))

/** Llena una tarjeta de gasto: fecha y total arriba, comercio y detalle abajo, ícono de estado a la derecha. */
fun ItemGastoBinding.mostrar(g: Gasto, simbolos: Map<String, String>, onClick: (Gasto) -> Unit) {
    val ctx = root.context
    fecha.text = g.fecha.format(fechaLarga).replaceFirstChar { it.uppercase() }
    total.text = Fmt.monto(g.total, g.moneda, simbolos)
    comercio.text = g.comercio.ifEmpty { "Sin comercio" }
    detalle.text = listOfNotNull(
        g.formaPago.ifEmpty { Csv.SIN_FORMA },
        g.cuit.takeIf { it.isNotEmpty() }?.let { "CUIT $it" },
    ).joinToString(" · ")
    // Verde = informado, rojo = sin informar. Íconos distintos para no depender solo del color.
    val (icono, color, desc) = if (g.informado) {
        Triple(R.drawable.ic_check_circle, R.color.estado_informado, "Informado")
    } else {
        Triple(R.drawable.ic_pending, R.color.estado_pendiente, "Sin informar")
    }
    estado.setImageResource(icono)
    estado.imageTintList = ColorStateList.valueOf(ContextCompat.getColor(ctx, color))
    estado.contentDescription = desc
    root.setOnClickListener { onClick(g) }
}

class GastosAdapter(private val onClick: (Gasto) -> Unit) :
    ListAdapter<Gasto, GastosAdapter.VH>(object : DiffUtil.ItemCallback<Gasto>() {
        override fun areItemsTheSame(a: Gasto, b: Gasto) = a.id == b.id
        override fun areContentsTheSame(a: Gasto, b: Gasto) = a == b
    }) {

    var simbolos: Map<String, String> = emptyMap()

    class VH(val b: ItemGastoBinding) : RecyclerView.ViewHolder(b.root)

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int) =
        VH(ItemGastoBinding.inflate(LayoutInflater.from(parent.context), parent, false))

    override fun onBindViewHolder(holder: VH, position: Int) =
        holder.b.mostrar(getItem(position), simbolos, onClick)
}
