package ar.ticketocr

import java.time.LocalDate

/** Período para filtrar gastos por fecha del ticket. */
sealed class Periodo(val etiqueta: String) {
    object Todos : Periodo("Todos los no informados")
    class UltimosDias(val dias: Int) : Periodo("Últimos $dias días")
    object EsteMes : Periodo("Este mes")
    object MesAnterior : Periodo("Mes anterior")
    class Rango(val desde: LocalDate, val hasta: LocalDate) :
        Periodo("Del ${Fmt.fecha(desde)} al ${Fmt.fecha(hasta)}")

    /** Límites [desde, hasta] inclusive; null = sin límite. */
    fun limites(hoy: LocalDate): Pair<LocalDate?, LocalDate?> = when (this) {
        Todos -> null to null
        is UltimosDias -> hoy.minusDays(dias - 1L) to hoy
        EsteMes -> hoy.withDayOfMonth(1) to hoy
        MesAnterior -> hoy.minusMonths(1).withDayOfMonth(1).let { it to it.plusMonths(1).minusDays(1) }
        is Rango -> desde to hasta
    }
}

object Csv {
    const val SIN_FORMA = "Sin especificar"

    /** CSV separado por ';' con decimales con coma, para Excel en español. */
    fun generar(gastos: List<Gasto>): String {
        fun q(s: String) = "\"" + s.replace("\"", "\"\"") + "\""
        fun num(v: Double) = "%.2f".format(java.util.Locale.ROOT, v).replace('.', ',')
        return buildString {
            append("fecha;comercio;cuit;forma_pago;moneda;total;texto_ocr\r\n")
            gastos.forEach {
                // Una sola celda por ticket: los renglones del OCR se unen con " | "
                val texto = it.textoOcr.lines().map(String::trim).filter(String::isNotEmpty).joinToString(" | ")
                append(
                    listOf(
                        q(Fmt.fecha(it.fecha)), q(it.comercio), q(it.cuit),
                        q(it.formaPago.ifEmpty { SIN_FORMA }), q(it.moneda), num(it.total), q(texto),
                    ).joinToString(";")
                )
                append("\r\n")
            }
        }
    }
}

/** Tabla de totales: una fila por día, una columna por forma de pago. */
data class TablaTotales(
    val dias: List<LocalDate>,          // del más reciente al más antiguo
    val formas: List<String>,           // columnas con algún gasto en el período
    val celdas: Map<Pair<LocalDate, String>, Double>,
    val porDia: Map<LocalDate, Double>,
    val porForma: Map<String, Double>,
    val total: Double,
    val cantidad: Int,
) {
    companion object {
        fun armar(
            gastos: List<Gasto>,
            hasta: LocalDate,
            dias: Int,
            moneda: String,
            ordenFormas: List<String>,
        ): TablaTotales {
            val desde = hasta.minusDays(dias - 1L)
            val sel = gastos.filter { it.moneda == moneda && !it.fecha.isBefore(desde) && !it.fecha.isAfter(hasta) }
            fun forma(g: Gasto) = g.formaPago.ifEmpty { Csv.SIN_FORMA }

            val celdas = sel.groupBy { it.fecha to forma(it) }.mapValues { (_, v) -> v.sumOf { it.total } }
            val porForma = sel.groupBy(::forma).mapValues { (_, v) -> v.sumOf { it.total } }
            val presentes = porForma.keys
            val formas = ordenFormas.filter { it in presentes } +
                presentes.filter { it !in ordenFormas }.sorted()
            return TablaTotales(
                dias = (0 until dias).map { hasta.minusDays(it.toLong()) },
                formas = formas,
                celdas = celdas,
                porDia = sel.groupBy { it.fecha }.mapValues { (_, v) -> v.sumOf { it.total } },
                porForma = porForma,
                total = sel.sumOf { it.total },
                cantidad = sel.size,
            )
        }
    }
}

/** Totalizadores del dashboard. Los importes se agrupan por moneda (no se suman entre sí). */
data class Resumen(
    val cantidad: Int,
    val totalPorMoneda: Map<String, Double>,
    val mesCantidad: Int,
    val mesPorMoneda: Map<String, Double>,
    val pendientesCantidad: Int,
    val pendientesPorMoneda: Map<String, Double>,
    val informadosCantidad: Int,
    /**
     * Últimos [DIAS_FORMAS] días: por moneda, las formas de pago con gastos y su total,
     * de mayor a menor. La lista sale de los datos, no de la configuración.
     */
    val formasPorMoneda: Map<String, List<Pair<String, Double>>>,
) {
    companion object {
        const val DIAS_FORMAS = 30

        fun armar(gastos: List<Gasto>, hoy: LocalDate): Resumen {
            fun porMoneda(l: List<Gasto>) = l.groupBy { it.moneda }.mapValues { (_, v) -> v.sumOf { it.total } }
            val inicioMes = hoy.withDayOfMonth(1)
            val mes = gastos.filter { !it.fecha.isBefore(inicioMes) && !it.fecha.isAfter(hoy) }
            val pend = gastos.filter { !it.informado }
            val desde = hoy.minusDays(DIAS_FORMAS - 1L)
            val periodo = gastos.filter { !it.fecha.isBefore(desde) && !it.fecha.isAfter(hoy) }
            return Resumen(
                cantidad = gastos.size,
                totalPorMoneda = porMoneda(gastos),
                mesCantidad = mes.size,
                mesPorMoneda = porMoneda(mes),
                pendientesCantidad = pend.size,
                pendientesPorMoneda = porMoneda(pend),
                informadosCantidad = gastos.size - pend.size,
                formasPorMoneda = periodo.groupBy { it.moneda }.mapValues { (_, l) ->
                    l.groupBy { it.formaPago.ifEmpty { Csv.SIN_FORMA } }
                        .map { (f, v) -> f to v.sumOf { it.total } }
                        .sortedWith(compareByDescending<Pair<String, Double>> { it.second }.thenBy { it.first })
                },
            )
        }
    }
}
