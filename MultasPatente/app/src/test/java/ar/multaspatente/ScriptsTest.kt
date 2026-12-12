package ar.multaspatente

import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.File

class ScriptsTest {
    /** Vuelca los scripts para chequear su sintaxis con node (si está disponible). */
    @Test fun volcarScripts() {
        val dir = File(System.getProperty("java.io.tmpdir"), "multas-js").apply { mkdirs() }
        for (s in Sitio.values()) {
            File(dir, "${s.name}-estado.js").writeText(s.scriptEstado("AB123CD"))
            File(dir, "${s.name}-enviar.js").writeText(s.scriptEnviar)
            File(dir, "${s.name}-captcha.js").writeText(s.scriptVerCaptcha)
            File(dir, "${s.name}-resultado.js").writeText(s.scriptVerResultado)
        }
    }

    @Test fun recorte() {
        val t = "Inicio\nMenú\nConsulta de infracciones\nDominio AB123CD\nActa 123 $ 45.000\n¿No estás de acuerdo con alguna?\nPie"
        assertEquals("Dominio AB123CD\nActa 123 $ 45.000", Resumen.recortar(t, "AB123CD"))
    }
}
