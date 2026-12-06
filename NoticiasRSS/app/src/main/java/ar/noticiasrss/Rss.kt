package ar.noticiasrss

import org.xmlpull.v1.XmlPullParser
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone

/** Nota tal como viene del feed (HTML sin procesar). */
data class Item(
    val titulo: String,
    val link: String,
    val resumen: String,
    val contenido: String,
    val imagen: String?,
    val fecha: Long,
    val autor: String,
)

/** Lector de RSS 2.0 y Atom. Trabaja sobre un XmlPullParser sin namespaces (los prefijos quedan en el nombre). */
object RssParser {
    private const val MAX_ITEMS = 50

    fun parse(p: XmlPullParser): List<Item> {
        val out = ArrayList<Item>()
        try {
            var ev = p.eventType
            while (ev != XmlPullParser.END_DOCUMENT) {
                if (ev == XmlPullParser.START_TAG && (p.name == "item" || p.name == "entry")) {
                    leerItem(p)?.let { out.add(it) }
                    if (out.size >= MAX_ITEMS) break
                }
                ev = p.next()
            }
        } catch (e: Exception) {
            if (out.isEmpty()) throw e
        }
        return out
    }

    private fun leerItem(p: XmlPullParser): Item? {
        val depth = p.depth
        var titulo = ""; var link = ""; var desc = ""; var cont = ""; var autor = ""
        var img: String? = null; var thumb: String? = null; var fecha = 0L
        while (true) {
            val ev = p.next()
            if (ev == XmlPullParser.END_DOCUMENT) break
            if (ev == XmlPullParser.END_TAG && p.depth == depth) break
            if (ev != XmlPullParser.START_TAG) continue
            when (p.name) {
                "title" -> titulo = texto(p)
                "link" -> {
                    val href = p.getAttributeValue(null, "href")
                    if (href != null) {
                        val rel = p.getAttributeValue(null, "rel")
                        if (rel == null || rel == "alternate") link = href
                        texto(p)
                    } else link = texto(p).trim()
                }
                "description", "summary" -> if (desc.isEmpty()) desc = texto(p)
                "content:encoded", "content" -> cont = texto(p)
                "dc:creator", "author" -> if (autor.isEmpty()) autor = texto(p).trim()
                "pubDate", "dc:date", "published", "updated" -> if (fecha == 0L) fecha = fecha(texto(p).trim())
                "enclosure" -> {
                    val url = p.getAttributeValue(null, "url"); val tipo = p.getAttributeValue(null, "type")
                    if (img == null && url != null && esImagen(url, tipo, null)) img = url
                }
                "media:content" -> {
                    val url = p.getAttributeValue(null, "url")
                    if (img == null && url != null && esImagen(url, p.getAttributeValue(null, "type"), p.getAttributeValue(null, "medium"))) img = url
                }
                "media:thumbnail" -> {
                    val url = p.getAttributeValue(null, "url")
                    if (thumb == null && url != null) thumb = url
                }
            }
        }
        if (titulo.isBlank()) return null
        val imagen = img ?: thumb ?: primeraImagen(cont) ?: primeraImagen(desc)
        return Item(titulo.trim(), link, desc, cont, imagen?.let(::mejorarImagen), fecha, autor)
    }

    /** Texto del elemento actual (incluye CDATA); deja el parser en su END_TAG. */
    private fun texto(p: XmlPullParser): String {
        val depth = p.depth
        val sb = StringBuilder()
        while (true) {
            val ev = p.next()
            if (ev == XmlPullParser.END_DOCUMENT) break
            if (ev == XmlPullParser.END_TAG && p.depth == depth) break
            if (ev == XmlPullParser.TEXT) sb.append(p.text)
        }
        return sb.toString()
    }

    private val IMG_EXT = Regex("\\.(jpe?g|png|webp|gif)(\\?.*)?$", RegexOption.IGNORE_CASE)
    private fun esImagen(url: String, tipo: String?, medium: String?): Boolean {
        if (medium == "video" || medium == "audio") return false
        if (tipo != null) return tipo.startsWith("image")
        return medium == "image" || IMG_EXT.containsMatchIn(url)
    }

    private val IMG_TAG = Regex("<img[^>]+src=[\"']([^\"']+)[\"']", RegexOption.IGNORE_CASE)
    private fun primeraImagen(html: String): String? =
        IMG_TAG.find(html)?.groupValues?.get(1)?.takeIf { it.startsWith("http") }

    /** La BBC entrega miniaturas de 240 px; hay la misma foto en 800 px. */
    private fun mejorarImagen(url: String) = url.replace("/ace/standard/240/", "/ace/standard/800/")

    private val FORMATOS = listOf(
        "EEE, dd MMM yyyy HH:mm:ss Z", "EEE, dd MMM yyyy HH:mm:ss zzz", "EEE, d MMM yyyy HH:mm:ss Z",
        "dd MMM yyyy HH:mm:ss Z", "yyyy-MM-dd'T'HH:mm:ssXXX", "yyyy-MM-dd'T'HH:mm:ss.SSSXXX",
        "yyyy-MM-dd'T'HH:mm:ss'Z'", "yyyy-MM-dd HH:mm:ss",
    )

    fun fecha(s: String): Long {
        if (s.isEmpty()) return 0L
        for (f in FORMATOS) {
            try {
                val d = SimpleDateFormat(f, Locale.ENGLISH).apply { timeZone = TimeZone.getTimeZone("UTC") }
                return d.parse(s)?.time ?: continue
            } catch (_: Exception) {
            }
        }
        return 0L
    }
}
