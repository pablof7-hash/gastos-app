package ar.multaspatente

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PatenteTest {
    @Test fun valida() {
        assertTrue(Patente.valida("AB123CD")); assertTrue(Patente.valida("ABC123"))
        assertTrue(Patente.valida("123ABC")); assertTrue(Patente.valida("A123BCD"))
        assertFalse(Patente.valida("AB12CD")); assertFalse(Patente.valida("ABCD12"))
    }
    @Test fun normalizaYFormatea() {
        assertEquals("AB123CD", Patente.normalizar(" ab 123-cd "))
        assertEquals("AB 123 CD", Patente.formatear("AB123CD"))
        assertEquals("ABC 123", Patente.formatear("ABC123"))
        assertEquals("A123 BCD", Patente.formatear("A123BCD"))
    }
    @Test fun mercosurEnFoto() {
        assertEquals("AE123FG", Patente.buscar("REPUBLICA ARGENTINA\nAE 123 FG\nMERCOSUR"))
    }
    @Test fun viejaEnFoto() {
        assertEquals("FLY888", Patente.buscar("Peugeot\nFLY 888\nCAPITAL FEDERAL"))
    }
    @Test fun corrigeConfusiones() {
        // O leída como 0 y 1 leído como I
        assertEquals("OB123CD", Patente.buscar("REPUBLICA ARGENTINA\n0B I23 CD"))
    }
    @Test fun sinPatente() {
        assertNull(Patente.buscar("REPUBLICA ARGENTINA\nMERCOSUR"))
    }
}
