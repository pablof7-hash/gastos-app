package ar.noticiasrss

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.kxml2.io.KXmlParser
import java.io.StringReader
import org.junit.Test

class RssParserTest {
    private fun parse(xml: String) = RssParser.parse(KXmlParser().also { it.setInput(StringReader(xml)) })

    @Test fun rssConImagenYCdata() {
        val items = parse("""<?xml version="1.0"?><rss xmlns:media="m" xmlns:content="c" xmlns:dc="d"><channel><title>X</title>
            <item><title>Hola &amp; chau</title><link>https://a.com/1</link><description><![CDATA[<p>Resumen</p>]]></description>
            <content:encoded><![CDATA[<p>Texto <img src="https://a.com/x.jpg"> largo</p>]]></content:encoded>
            <dc:creator>Ana</dc:creator><pubDate>Sat, 05 Dec 2026 14:30:00 -0300</pubDate>
            <media:content url="https://a.com/v.mp4" medium="video"/><media:content url="https://a.com/f.jpg" medium="image"/></item>
            <item><title>Sin imagen</title><link>https://a.com/2</link></item></channel></rss>""")
        assertEquals(2, items.size)
        assertEquals("Hola & chau", items[0].titulo)
        assertEquals("https://a.com/1", items[0].link)
        assertEquals("https://a.com/f.jpg", items[0].imagen)
        assertEquals("Ana", items[0].autor)
        assertTrue(items[0].contenido.contains("Texto"))
        assertEquals(1796491800000L, items[0].fecha)
        assertNull(items[1].imagen)
    }

    @Test fun imagenDeEnclosureYMiniaturaBbc() {
        val items = parse("""<rss><channel><item><title>A</title><enclosure url="https://a.com/e.jpg" type="image/jpeg"/></item>
            <item><title>B</title><media:thumbnail url="https://ichef.bbci.co.uk/ace/standard/240/x.jpg"/></item></channel></rss>""")
        assertEquals("https://a.com/e.jpg", items[0].imagen)
        assertEquals("https://ichef.bbci.co.uk/ace/standard/800/x.jpg", items[1].imagen)
    }

    @Test fun atom() {
        val items = parse("""<feed><entry><title>T</title><link rel="alternate" href="https://a.com/z"/><link rel="self" href="https://a.com/self"/>
            <summary>S</summary><updated>2026-12-05T10:00:00Z</updated></entry></feed>""")
        assertEquals(1, items.size)
        assertEquals("https://a.com/z", items[0].link)
        assertNotNull(items[0].fecha.takeIf { it > 0 })
    }

    @Test fun descartaNotasSinTitulo() {
        assertEquals(0, parse("<rss><channel><item><link>x</link></item></channel></rss>").size)
    }
}
