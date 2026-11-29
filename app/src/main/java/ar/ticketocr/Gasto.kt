package ar.ticketocr

import java.text.NumberFormat
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

data class Gasto(
    val id: Long = 0,
    val fecha: LocalDate,
    val comercio: String,
    val cuit: String,
    val total: Double,
    val moneda: String,       // "ARS" o "USD"
    val formaPago: String,
    val textoOcr: String = "",
    val creado: Long = System.currentTimeMillis(),
    val informado: Boolean = false,
    val informadoEn: Long? = null,
)

object Monedas {
    const val ARS = "ARS"
    const val USD = "USD"
    val todas = listOf(ARS, USD)
    fun simbolo(m: String) = if (m == USD) "US$" else "$"
}

val FORMAS_PAGO_DEFAULT = listOf("MercadoPago", "Efectivo", "Débito", "Crédito")

object Fmt {
    val fecha: DateTimeFormatter = DateTimeFormatter.ofPattern("dd/MM/yyyy")
    private val ar = Locale("es", "AR")

    fun importe(v: Double): String = NumberFormat.getNumberInstance(ar).apply {
        minimumFractionDigits = 2; maximumFractionDigits = 2
    }.format(v)

    fun fecha(d: LocalDate): String = d.format(fecha)

    /** Acepta d/M/yyyy, dd-MM-yy, dd.MM.yyyy. */
    fun parseFecha(s: String): LocalDate? {
        val m = Regex("""^\s*(\d{1,2})\s*[/\-.]\s*(\d{1,2})\s*[/\-.]\s*(\d{4}|\d{2})\s*$""").find(s) ?: return null
        var y = m.groupValues[3].toInt()
        if (y < 100) y += 2000
        return runCatching { LocalDate.of(y, m.groupValues[2].toInt(), m.groupValues[1].toInt()) }.getOrNull()
    }
}
