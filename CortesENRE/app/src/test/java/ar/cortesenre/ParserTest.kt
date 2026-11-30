package ar.cortesenre

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ParserTest {
    private fun recurso(n: String) = javaClass.classLoader!!.getResource(n).readText(Charsets.UTF_8)

    @Test fun mapaFormatoViejo() {
        val m = Parser.parsearMapa(recurso("datos.js"))
        assertEquals(59 + 19 + 58 + 6, m.puntos.size)
        val p = m.puntos.first()
        assertEquals(Empresa.EDESUR, p.empresa)
        assertEquals(Tension.MEDIA, p.tension)
        assertEquals("EZEIZA", p.partido)
        assertEquals("TRISTAN SUAREZ", p.localidad)
        assertEquals(3, p.usuarios)
        assertEquals("2026-11-30 18:34", p.normalizacion)
        assertEquals("270-3-36/270-3-36", p.claveAlimentador)
        assertEquals(5619, m.totales[Empresa.EDENOR])
        assertEquals(11956, m.totales[Empresa.EDESUR])
        assertTrue(m.puntos.any { it.empresa == Empresa.EDENOR && it.tension == Tension.BAJA })
    }

    @Test fun mapaFormatoNuevo() {
        val m = Parser.parsearMapa(recurso("datos2.js"))
        assertEquals(116 + 5 + 56 + 6, m.puntos.size)
        assertEquals(1045, m.totales[Empresa.EDENOR])
        assertEquals(23172, m.totales[Empresa.EDESUR])
        assertTrue(m.obtenido.contains("16:55"))
        val bt = m.puntos.last()
        assertEquals(Tension.BAJA, bt.tension)
        assertEquals("ALMAGRO", bt.localidad)
        assertEquals(9, bt.usuarios)
    }

    @Test fun tablas() {
        val eds = Parser.parsearTabla(recurso("data_EDS.js"))!!
        assertEquals(Empresa.EDESUR, eds.empresa)
        assertEquals(23172, eds.sinSuministro)
        val c = eds.cortes.first { it.tipo == TipoCorteTabla.PROGRAMADO }
        assertEquals("43-LINIERS", c.subestacion)
        assertEquals("043-1-16/043-1-16", c.claveAlimentador)
        val edn = Parser.parsearTabla(recurso("data_EDN.js"))!!
        assertEquals(1045, edn.sinSuministro)
        assertEquals("LIBERTAD/361-TR1/361-5515", edn.cortes.first().claveAlimentador)
        assertEquals("", edn.cortes.first().subestacion)
    }

    @Test fun noInforma() {
        val t = Parser.parsearTabla("""var data = {"empresa":"EDENOR","totalUsuariosSinSuministro":"N/A","cortesServicioMedia":[]}""")!!
        assertTrue(t.noInforma)
    }

    @Test fun analisisCercaDeLiniers() {
        val m = Parser.parsearMapa(recurso("datos2.js"))
        val tablas = listOfNotNull(
            Parser.parsearTabla(recurso("data_EDS.js")),
            Parser.parsearTabla(recurso("data_EDN.js"))
        ).associateBy { it.empresa }
        // Liniers, CABA
        val r = Analisis.analizar(-34.6420, -58.5200, 2.0, m, tablas, "")
        assertTrue(r.cercanos.isNotEmpty())
        assertTrue(r.cercanos.all { it.distanciaKm <= 2.0 })
        assertTrue(r.fallas.isNotEmpty())
        r.fallas.forEach { println("${it.cercana} ${it.distanciaKm} ${it.titulo} | ${it.detalle}") }
        r.cercanos.forEach { println("${Analisis.fmtKm(it.distanciaKm)} ${it.empresa} ${it.tension} ${it.localidad} ${it.usuariosEnRadio} ${it.usuariosAlimentador}") }
        assertNotNull(r.fallas.firstOrNull { it.cercana })
    }

    @Test fun distancia() {
        // Obelisco -> Congreso ~ 1,3 km
        val d = Analisis.distanciaKm(-34.6037, -58.3816, -34.6097, -58.3926)
        assertTrue(d in 1.0..1.4)
    }
}
