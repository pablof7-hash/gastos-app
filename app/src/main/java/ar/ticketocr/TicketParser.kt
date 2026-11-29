package ar.ticketocr

import java.text.Normalizer
import java.util.Calendar
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/** Una línea reconocida por el OCR con su posición en la imagen. */
data class OcrLine(
    val text: String,
    val left: Int = 0,
    val top: Int = 0,
    val right: Int = 0,
    val bottom: Int = 0,
) {
    val height get() = max(1, bottom - top)
    val centerY get() = (top + bottom) / 2
}

data class TicketData(
    val comercio: String?,
    val cuit: String?,
    val fecha: String?,   // dd/MM/yyyy
    val total: Double?,   // en pesos
)

/**
 * Extrae comercio, CUIT, fecha y total de un ticket argentino
 * a partir de las líneas de texto del OCR. Heurísticas, no magia.
 */
object TicketParser {

    fun parse(rawLines: List<OcrLine>): TicketData {
        val lines = rawLines
            .filter { it.text.isNotBlank() }
            .sortedWith(compareBy({ it.top }, { it.left }))
        return TicketData(
            comercio = findComercio(lines),
            cuit = findCuit(lines),
            fecha = findFecha(lines),
            total = findTotal(lines),
        )
    }

    /** Conveniencia para texto plano (sin posiciones), una línea por renglón. */
    fun parseText(text: String): TicketData =
        parse(text.lines().mapIndexed { i, t -> OcrLine(t, 0, i * 20, 100, i * 20 + 15) })

    // ---------- Normalización ----------

    fun norm(s: String): String =
        Normalizer.normalize(s, Normalizer.Form.NFD)
            .replace(Regex("\\p{M}+"), "")
            .uppercase()

    // ---------- Importes ----------

    private val amountToken = Regex("""\d[\d.,]*\d|\d""")

    /** Convierte "12.345,67", "12345.67", "1.234" o "$ 99" a Double. */
    fun parseAmount(token: String): Double? {
        val t = token.trim().trim('.', ',').replace(" ", "")
        if (t.isEmpty() || !t[0].isDigit()) return null
        val lastSep = max(t.lastIndexOf(','), t.lastIndexOf('.'))
        return if (lastSep >= 0 && t.length - lastSep - 1 in 1..2) {
            val intPart = t.substring(0, lastSep).replace(".", "").replace(",", "")
            val dec = t.substring(lastSep + 1)
            "${intPart.ifEmpty { "0" }}.$dec".toDoubleOrNull()
        } else {
            t.replace(".", "").replace(",", "").toDoubleOrNull()
        }
    }

    /** Importes que aparecen en un texto, ignorando fechas, horas, CUIT y porcentajes. */
    fun amountsIn(text: String): List<Double> {
        val cleaned = text
            .replace(dateRegex, " ")
            .replace(cuitRegex, " ")
            .replace(Regex("""\b\d{1,2}:\d{2}(:\d{2})?\b"""), " ")
            .replace(Regex("""\d+([.,]\d+)?\s*%"""), " ")
            // OCR suele separar los centavos: "1.234, 50" -> "1.234,50"
            .replace(Regex("""(\d)\s*([.,])\s+(\d{2})\b"""), "$1$2$3")
        return amountToken.findAll(cleaned).mapNotNull { parseAmount(it.value) }.toList()
    }

    // ---------- Total ----------

    private val totalWord = Regex("""\bT[O0]TAL\b""")
    private val totalExclusions = Regex(
        """\b(IVA|ITEMS?|ARTICULOS|CANT|UNIDADES|DESC|AHORRO|BONIF|PERCEP|IMPUESTO|NETO)"""
    )

    private fun isTotalLine(text: String): Boolean {
        val n = norm(text)
        if (!totalWord.containsMatchIn(n)) return false
        if (Regex("""SUB[\s-]*T[O0]TAL""").containsMatchIn(n)) return false
        return !totalExclusions.containsMatchIn(n)
    }

    private fun findTotal(lines: List<OcrLine>): Double? {
        val candidates = mutableListOf<Double>()
        for ((i, line) in lines.withIndex()) {
            if (!isTotalLine(line.text)) continue
            // 1) Importe en la misma línea, después de la palabra TOTAL
            val afterWord = norm(line.text).let { n ->
                val m = totalWord.find(n)
                if (m != null) line.text.substring(min(line.text.length, m.range.last + 1)) else line.text
            }
            var found = amountsIn(afterWord)
            // 2) Otra línea en la misma fila, hacia la derecha (columna de importes)
            if (found.isEmpty()) {
                found = lines.filter { it !== line && sameRow(it, line) && it.left >= line.left }
                    .flatMap { amountsIn(it.text) }
            }
            // 3) La línea siguiente
            if (found.isEmpty()) {
                lines.getOrNull(i + 1)?.let { next ->
                    if (next.top - line.bottom < 2.5 * line.height) found = amountsIn(next.text)
                }
            }
            candidates += found.filter { it > 0 }
        }
        if (candidates.isNotEmpty()) return candidates.max()

        // Respaldo: el mayor importe con "$" o con centavos
        val all = lines.flatMap { l ->
            val n = l.text
            amountsIn(n).filter { n.contains('$') || Regex("""\d[.,]\d{2}\b""").containsMatchIn(n) }
        }.filter { it in 0.01..100_000_000.0 }
        return all.maxOrNull()
    }

    private fun sameRow(a: OcrLine, b: OcrLine): Boolean {
        val overlap = min(a.bottom, b.bottom) - max(a.top, b.top)
        return overlap > 0.5 * min(a.height, b.height) ||
            abs(a.centerY - b.centerY) < 0.4 * max(a.height, b.height)
    }

    // ---------- Fecha ----------

    private val dateRegex =
        Regex("""\b(\d{1,2})\s?[/\-.]\s?(\d{1,2})\s?[/\-.]\s?(\d{4}|\d{2})\b""")
    private val dateExclusions = listOf("INICIO", "INIC", "ACTIV", "VTO", "VENC", "CAE", "C.A.I", "CAI")

    private fun findFecha(lines: List<OcrLine>): String? {
        data class Cand(val date: String, val labeled: Boolean, val ymd: Int)

        val currentYear = Calendar.getInstance().get(Calendar.YEAR)
        val cands = mutableListOf<Cand>()
        for (l in lines) {
            val n = norm(l.text)
            if (dateExclusions.any { n.contains(it) }) continue
            for (m in dateRegex.findAll(l.text)) {
                val d = m.groupValues[1].toInt()
                val mo = m.groupValues[2].toInt()
                var y = m.groupValues[3].toInt()
                if (y < 100) y += 2000
                if (d !in 1..31 || mo !in 1..12 || y !in 2000..currentYear + 1) continue
                cands += Cand(
                    "%02d/%02d/%04d".format(d, mo, y),
                    n.contains("FECHA") || n.contains("FEC."),
                    y * 10000 + mo * 100 + d,
                )
            }
        }
        return (cands.firstOrNull { it.labeled } ?: cands.firstOrNull())?.date
    }

    // ---------- CUIT ----------

    private val cuitRegex = Regex("""\b(20|23|24|27|30|33|34)\s?-?\s?(\d{8})\s?-?\s?(\d)\b""")

    private fun findCuit(lines: List<OcrLine>): String? {
        for (l in lines) {
            val m = cuitRegex.find(l.text) ?: continue
            // Saltear el CUIT del cliente si viene rotulado
            if (norm(l.text).contains("CLIENTE")) continue
            return "${m.groupValues[1]}-${m.groupValues[2]}-${m.groupValues[3]}"
        }
        return null
    }

    // ---------- Comercio ----------

    private val notMerchant = listOf(
        "TICKET", "FACTURA", "ORIGINAL", "DUPLICADO", "CUIT", "C.U.I.T", "IVA ", "I.V.A",
        "RESPONSABLE", "INSCRIPTO", "MONOTRIBUT", "CONSUMIDOR", "EXENTO", "FECHA", "HORA",
        "P.V.", "PTO", "NRO", "N°", "ING. BR", "INGRESOS BRUTOS", "IIBB", "INICIO", "DOMICILIO",
        "DIRECCION", "TEL", "CAJA", "CAJERO", "COMPROBANTE", "COD.", "BIENVENIDO", "GRACIAS",
        "DEFENSA", "WWW.", "HTTP", "@", "CAE", "A CONSUMIDOR",
    )

    private fun findComercio(lines: List<OcrLine>): String? {
        // 1) Rótulo explícito "Razón social"
        for ((i, l) in lines.withIndex()) {
            val n = norm(l.text)
            if (n.contains("RAZON SOCIAL") || n.contains("RAZ. SOC") || n.contains("RAZ.SOC")) {
                val after = l.text.substringAfter(':', "").trim()
                if (after.length >= 3) return clean(after)
                lines.getOrNull(i + 1)?.let { if (looksLikeName(it.text)) return clean(it.text) }
            }
        }
        // 2) Primera línea "con forma de nombre" en la parte superior del ticket
        val head = lines.take(max(8, lines.size / 3))
        head.firstOrNull { looksLikeName(it.text) }?.let { return clean(it.text) }
        return null
    }

    private fun looksLikeName(text: String): Boolean {
        val t = text.trim()
        val letters = t.count { it.isLetter() }
        val digits = t.count { it.isDigit() }
        if (letters < 3 || digits > letters) return false
        val n = norm(t)
        if (notMerchant.any { n.contains(it) }) return false
        if (Regex("""^(CALLE|AV\.?|AVDA|AVENIDA)\b""").containsMatchIn(n)) return false
        return true
    }

    private fun clean(s: String) = s.trim().trim('*', '-', '=', ':').trim().replace(Regex("\\s+"), " ")
}
