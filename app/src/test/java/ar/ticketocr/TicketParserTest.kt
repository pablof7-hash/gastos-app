package ar.ticketocr

import org.junit.Assert.assertEquals
import org.junit.Test

class TicketParserTest {

    @Test fun amounts() {
        assertEquals(12345.67, TicketParser.parseAmount("12.345,67")!!, 0.001)
        assertEquals(12345.67, TicketParser.parseAmount("12345.67")!!, 0.001)
        assertEquals(1234.0, TicketParser.parseAmount("1.234")!!, 0.001)
        assertEquals(99.5, TicketParser.parseAmount("99,5")!!, 0.001)
        assertEquals(listOf(1234.5), TicketParser.amountsIn("TOTAL \$ 1.234, 50"))
    }

    @Test fun supermercado() {
        val t = TicketParser.parseText(
            """
            SUPERMERCADO LA ESQUINA S.R.L.
            C.U.I.T. Nro: 30-71234567-9
            Av. Rivadavia 1234 - CABA
            Ing. Brutos: 901-123456-7
            Inicio de Act.: 01/03/2015
            IVA RESPONSABLE INSCRIPTO
            A CONSUMIDOR FINAL
            TIQUE  P.V. Nro.: 0003  Nro. T. 00012345
            Fecha 14/11/2026   Hora 18:32:10
            LECHE ENTERA 1L        2 x 1.250,00
                                       2.500,00
            PAN LACTAL                 3.100,50
            SUBTOTAL                   5.600,50
            TOTAL                $     5.600,50
            SU PAGO                    6.000,00
            VUELTO                       399,50
            """.trimIndent()
        )
        assertEquals("SUPERMERCADO LA ESQUINA S.R.L.", t.comercio)
        assertEquals("30-71234567-9", t.cuit)
        assertEquals("14/11/2026", t.fecha)
        assertEquals(5600.50, t.total!!, 0.001)
    }

    @Test fun totalEnColumnaSeparada() {
        // ML Kit suele devolver "TOTAL" y el importe como líneas distintas en la misma fila
        val lines = listOf(
            OcrLine("FARMACIA CENTRAL", 10, 0, 300, 20),
            OcrLine("FECHA: 02-10-26", 10, 40, 200, 60),
            OcrLine("TOTAL", 10, 200, 80, 220),
            OcrLine("\$ 18.990,00", 220, 202, 330, 221),
            OcrLine("TOTAL ITEMS 3", 10, 240, 200, 260),
        )
        val t = TicketParser.parse(lines)
        assertEquals("FARMACIA CENTRAL", t.comercio)
        assertEquals("02/10/2026", t.fecha)
        assertEquals(18990.0, t.total!!, 0.001)
    }

    @Test fun razonSocialRotulada() {
        val t = TicketParser.parseText(
            """
            BIENVENIDO
            Razón Social: KIOSCO EL SOL SA
            CUIT 30-12345678-1
            T0TAL: 1.500
            """.trimIndent()
        )
        assertEquals("KIOSCO EL SOL SA", t.comercio)
        assertEquals(1500.0, t.total!!, 0.001)
    }
}
