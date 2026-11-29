package ar.ticketocr

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class ReportesTest {

    private val hoy = LocalDate.of(2026, 11, 29)

    private fun g(dia: Int, total: Double, forma: String, moneda: String = Monedas.ARS, mes: Int = 11) =
        Gasto(fecha = LocalDate.of(2026, mes, dia), comercio = "X", cuit = "", total = total,
            moneda = moneda, formaPago = forma)

    @Test fun periodos() {
        assertEquals(null to null, Periodo.Todos.limites(hoy))
        assertEquals(LocalDate.of(2026, 11, 23) to hoy, Periodo.UltimosDias(7).limites(hoy))
        assertEquals(LocalDate.of(2026, 10, 31) to hoy, Periodo.UltimosDias(30).limites(hoy))
        assertEquals(LocalDate.of(2026, 11, 1) to hoy, Periodo.EsteMes.limites(hoy))
        assertEquals(LocalDate.of(2026, 10, 1) to LocalDate.of(2026, 10, 31), Periodo.MesAnterior.limites(hoy))
        assertEquals(
            LocalDate.of(2026, 2, 1) to LocalDate.of(2026, 2, 28),
            Periodo.MesAnterior.limites(LocalDate.of(2026, 3, 31)),
        )
    }

    @Test fun parseFecha() {
        assertEquals(LocalDate.of(2026, 11, 5), Fmt.parseFecha("5/11/26"))
        assertEquals(LocalDate.of(2026, 11, 5), Fmt.parseFecha("05-11-2026"))
        assertNull(Fmt.parseFecha("31/02/2026"))
        assertNull(Fmt.parseFecha(""))
    }

    @Test fun csv() {
        val csv = Csv.generar(listOf(
            g(28, 1234.5, "Débito").copy(comercio = "LA \"ESQUINA\"", textoOcr = "linea 1\n\nlinea 2"),
            g(29, 10.0, "", Monedas.USD),
        ))
        val filas = csv.split("\r\n")
        assertEquals("fecha;comercio;cuit;forma_pago;moneda;total;texto_ocr", filas[0])
        assertEquals("\"28/11/2026\";\"LA \"\"ESQUINA\"\"\";\"\";\"Débito\";\"ARS\";1234,50;\"linea 1 | linea 2\"", filas[1])
        assertTrue(filas[2].contains("\"Sin especificar\";\"USD\";10,00"))
    }

    @Test fun tablaTotales() {
        val gastos = listOf(
            g(29, 100.0, "Efectivo"), g(29, 50.0, "Efectivo"), g(28, 200.0, "Crédito"),
            g(27, 30.0, "Vale"),                 // forma que ya no está configurada
            g(29, 999.0, "Efectivo", Monedas.USD), // otra moneda: no suma
            g(20, 777.0, "Efectivo"),            // fuera de los 7 días
        )
        val t = TablaTotales.armar(gastos, hoy, 7, Monedas.ARS, FORMAS_PAGO_DEFAULT)
        assertEquals(7, t.dias.size)
        assertEquals(hoy, t.dias.first())
        assertEquals(listOf("Efectivo", "Crédito", "Vale"), t.formas)
        assertEquals(150.0, t.celdas[hoy to "Efectivo"]!!, 0.001)
        assertEquals(150.0, t.porDia[hoy]!!, 0.001)
        assertEquals(200.0, t.porForma["Crédito"]!!, 0.001)
        assertEquals(380.0, t.total, 0.001)
        assertEquals(4, t.cantidad)

        val t30 = TablaTotales.armar(gastos, hoy, 30, Monedas.ARS, FORMAS_PAGO_DEFAULT)
        assertEquals(30, t30.dias.size)
        assertEquals(1157.0, t30.total, 0.001)
    }
}

class ResumenTest {
    private val hoy = LocalDate.of(2026, 11, 29)
    private fun g(f: LocalDate, total: Double, forma: String, moneda: String = Monedas.ARS, inf: Boolean = false) =
        Gasto(fecha = f, comercio = "", cuit = "", total = total, moneda = moneda, formaPago = forma, informado = inf)

    @Test fun resumen() {
        val r = Resumen.armar(listOf(
            g(hoy, 100.0, "Efectivo"),
            g(hoy.minusDays(1), 50.0, "Débito", inf = true),
            g(hoy.minusDays(2), 80.0, "Efectivo"),
            g(hoy.minusDays(1), 20.0, "Efectivo", Monedas.USD),
            g(LocalDate.of(2026, 10, 31), 300.0, "Transferencia"),          // día 30 hacia atrás: entra
            g(LocalDate.of(2026, 10, 30), 1000.0, "Crédito", inf = true),   // día 31: fuera
        ), hoy)
        assertEquals(6, r.cantidad)
        assertEquals(1530.0, r.totalPorMoneda[Monedas.ARS]!!, 0.001)
        assertEquals(4, r.mesCantidad)
        assertEquals(230.0, r.mesPorMoneda[Monedas.ARS]!!, 0.001)
        assertEquals(20.0, r.mesPorMoneda[Monedas.USD]!!, 0.001)
        assertEquals(4, r.pendientesCantidad)
        assertEquals(2, r.informadosCantidad)
        // Formas dinámicas: solo las que tienen datos, de mayor a menor; "Crédito" queda afuera
        assertEquals(
            listOf("Transferencia" to 300.0, "Efectivo" to 180.0, "Débito" to 50.0),
            r.formasPorMoneda[Monedas.ARS],
        )
        assertEquals(listOf("Efectivo" to 20.0), r.formasPorMoneda[Monedas.USD])
    }
}
