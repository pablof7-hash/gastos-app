package ar.cortesenre

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class ZonasTest {
    private val zonas = Zonas(File("src/main/assets/areas.json").readText())

    @Test fun puntosDelEnreCaenEnSuDistribuidora() {
        val js = javaClass.classLoader!!.getResource("datos2.js").readText()
        val puntos = Parser.parsearMapa(js).puntos.filter { it.empresa != null }
        val ok = puntos.count { zonas.distribuidoraElectrica(it.lat, it.lon) == it.empresa }
        println("Coinciden $ok de ${puntos.size}")
        puntos.filter { zonas.distribuidoraElectrica(it.lat, it.lon) != it.empresa }
            .forEach { println("  NO: ${it.empresa} ${it.partido} ${it.localidad} ${it.lat},${it.lon} -> ${zonas.distribuidoraElectrica(it.lat, it.lon)}") }
        assertTrue(ok >= puntos.size * 0.97)
    }

    @Test fun lugaresConocidos() {
        // Plaza de Mayo (Edesur), Belgrano (Edenor), San Isidro centro, Quilmes centro
        val plaza = zonas.zona(-34.6083, -58.3712)
        assertEquals("CABA", plaza.partido)
        assertEquals("EDESUR", plaza.luz?.nombre)
        assertEquals("MetroGAS", plaza.gas?.nombre)
        assertEquals(true, plaza.aysa)
        assertEquals("EDENOR", zonas.zona(-34.5627, -58.4565).luz?.nombre)
        val si = zonas.zona(-34.4708, -58.5286)
        assertEquals("SAN ISIDRO", si.partido)
        assertEquals("Naturgy BAN", si.gas?.nombre)
        val q = zonas.zona(-34.7206, -58.2546)
        assertEquals("QUILMES", q.partido)
        assertEquals("EDESUR", q.luz?.nombre)
        val bera = zonas.zona(-34.7636, -58.2112)
        assertEquals("BERAZATEGUI", bera.partido)
        assertEquals(false, bera.aysa)
        // Rosario: fuera del AMBA
        val ros = zonas.zona(-32.9468, -60.6393)
        assertEquals(null, ros.partido); assertEquals(null, ros.luz)
    }

    @Test fun todosLosPartidosTienenGasSalvoCanuelas() {
        val json = org.json.JSONObject(File("src/main/assets/areas.json").readText()).getJSONArray("partidos")
        val nombres = (0 until json.length()).map { json.getJSONObject(it).getString("nombre") }.toSet()
        val sinGas = nombres.filter { it !in Zonas.PARTIDOS_METROGAS && it !in Zonas.PARTIDOS_NATURGY }
        assertEquals(listOf("CAÑUELAS"), sinGas)
        assertEquals("Lomas de Zamora", Zonas.nombreLindo("LOMAS DE ZAMORA"))
        assertEquals("José C. Paz", Zonas.nombreLindo("JOSE C PAZ"))
    }
}
