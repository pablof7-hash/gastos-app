package ar.noticiasrss

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.Build
import android.text.Html
import android.util.LruCache
import android.util.Xml
import android.widget.ImageView
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.io.StringReader
import java.net.HttpURLConnection
import java.net.URL
import java.nio.charset.Charset
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit

object Red {
    private const val UA = "Mozilla/5.0 (Linux; Android 14; Mobile) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/130.0 Mobile Safari/537.36 NoticiasRSS/1.0"

    init { System.setProperty("http.keepAlive", "false") }

    class Respuesta(val datos: ByteArray, val tipo: String?)

    /** Descarga con redirecciones manuales (HttpURLConnection no sigue http -> https). */
    fun bajar(url: String, max: Int): Respuesta {
        var u = url
        repeat(6) {
            val c = URL(u).openConnection() as HttpURLConnection
            try {
                c.connectTimeout = 15000
                c.readTimeout = 20000
                c.instanceFollowRedirects = false
                c.setRequestProperty("User-Agent", UA)
                c.setRequestProperty("Accept", "application/rss+xml, application/xml, text/xml, image/*, */*")
                c.setRequestProperty("Connection", "close")
                val code = c.responseCode
                if (code in 300..399) {
                    val loc = c.getHeaderField("Location") ?: throw IOException("Redirección sin destino")
                    u = URL(URL(u), loc).toString()
                    return@repeat
                }
                if (code != 200) throw IOException("HTTP $code")
                val buf = java.io.ByteArrayOutputStream()
                c.inputStream.use { ins ->
                    val b = ByteArray(16 * 1024)
                    while (true) {
                        val n = ins.read(b)
                        if (n < 0) break
                        buf.write(b, 0, n)
                        if (buf.size() > max) throw IOException("Respuesta demasiado grande")
                    }
                }
                return Respuesta(buf.toByteArray(), c.contentType)
            } finally {
                c.disconnect()
            }
        }
        throw IOException("Demasiadas redirecciones")
    }
}

data class Nota(
    val titulo: String,
    val link: String,
    val resumen: String,
    val resumenHtml: String,
    val contenidoHtml: String,
    val imagen: String?,
    val fecha: Long,
    val autor: String,
)

object Repo {
    private val cache = HashMap<String, Pair<Long, List<Nota>>>()
    private const val VIGENCIA_MS = 5 * 60_000L

    fun actualizado(url: String): Long = cache[url]?.first ?: 0L

    suspend fun cargar(url: String, forzar: Boolean): List<Nota> {
        val c = cache[url]
        if (!forzar && c != null && System.currentTimeMillis() - c.first < VIGENCIA_MS) return c.second
        val notas = withContext(Dispatchers.IO) { descargar(url) }
        cache[url] = System.currentTimeMillis() to notas
        return notas
    }

    private val ENT = Regex("&([a-zA-Z][a-zA-Z0-9]*);")
    private val XML5 = setOf("amp", "lt", "gt", "quot", "apos")
    private val AMP = Regex("&(?![a-zA-Z][a-zA-Z0-9]*;|#[0-9]+;|#x[0-9a-fA-F]+;)")
    private val CHARSET = Regex("charset=([\\w-]+)", RegexOption.IGNORE_CASE)
    private val DECL = Regex("encoding=[\"']([\\w-]+)[\"']", RegexOption.IGNORE_CASE)

    private fun descargar(url: String): List<Nota> {
        val r = Red.bajar(url, 6_000_000)
        val cab = String(r.datos, 0, minOf(300, r.datos.size), Charsets.ISO_8859_1)
        val nombre = r.tipo?.let { CHARSET.find(it)?.groupValues?.get(1) } ?: DECL.find(cab)?.groupValues?.get(1) ?: "UTF-8"
        val cs = try { Charset.forName(nombre) } catch (_: Exception) { Charsets.UTF_8 }
        var xml = String(r.datos, cs).trimStart('\uFEFF', ' ', '\n', '\r', '\t')
        if (!xml.startsWith("<")) throw IOException("La respuesta no es un feed RSS")
        // Entidades HTML (&nbsp;, &hellip;...) y & sueltos no son XML válido: se resuelven antes de leer.
        xml = ENT.replace(xml) { m ->
            if (m.groupValues[1] in XML5) m.value
            else Html.fromHtml(m.value, Html.FROM_HTML_MODE_COMPACT).toString().takeIf { it != m.value } ?: ""
        }
        xml = AMP.replace(xml, "&amp;")
        val p = Xml.newPullParser()
        p.setInput(StringReader(xml))
        val items = RssParser.parse(p)
        if (items.isEmpty()) throw IOException("El feed no tiene notas")
        return items.map {
            val res = Texto.plano(it.resumen)
            Nota(Texto.plano(it.titulo), it.link, res.ifEmpty { Texto.plano(it.contenido).take(300) }, it.resumen, it.contenido, it.imagen, it.fecha, it.autor)
        }
    }
}

object Imagenes {
    private val mem = object : LruCache<String, Bitmap>((Runtime.getRuntime().maxMemory() / 8).toInt().coerceAtLeast(4 shl 20)) {
        override fun sizeOf(key: String, value: Bitmap) = value.byteCount
    }
    private val pool = ThreadPoolExecutor(3, 3, 5L, TimeUnit.SECONDS, LinkedBlockingQueue<Runnable>()).apply { allowCoreThreadTimeOut(true) }
    private val scope = CoroutineScope(SupervisorJob() + pool.asCoroutineDispatcher())

    /** Carga [url] en [v]; si el ImageView se reutiliza para otra imagen, descarta el resultado viejo. */
    fun cargar(v: ImageView, url: String, maxPx: Int, disco: File? = null, ok: () -> Unit = {}) {
        v.tag = url
        mem.get(url)?.let { v.setImageBitmap(it); ok(); return }
        v.setImageDrawable(null)
        scope.launch {
            val bmp = try { obtener(url, maxPx, disco) } catch (_: Exception) { null }
            if (bmp != null) {
                mem.put(url, bmp)
                withContext(Dispatchers.Main) { if (v.tag == url) { v.setImageBitmap(bmp); ok() } }
            }
        }
    }

    private fun obtener(url: String, maxPx: Int, disco: File?): Bitmap? {
        val datos = if (disco != null && disco.exists()) disco.readBytes()
        else Red.bajar(url, 4_000_000).datos.also { d -> disco?.let { it.parentFile?.mkdirs(); it.writeBytes(d) } }
        val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(datos, 0, datos.size, o)
        var s = 1
        while (o.outWidth / (s * 2) >= maxPx && o.outHeight / (s * 2) >= maxPx) s *= 2
        val o2 = BitmapFactory.Options().apply { inSampleSize = s }
        return BitmapFactory.decodeByteArray(datos, 0, datos.size, o2)
    }
}
