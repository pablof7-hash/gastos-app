package ar.editoria

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Rect
import androidx.exifinterface.media.ExifInterface
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import kotlin.math.abs
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** Preparación de la imagen para la API y restauración de la resolución original. */
object Imagen {
    /** Tamaños que acepta la API de imágenes de OpenAI. */
    val TAMANOS = listOf(1024 to 1024, 1536 to 1024, 1024 to 1536)

    class Preparada(val jpeg: ByteArray, val tam: Pair<Int, Int>, val area: Rect, val ancho: Int, val alto: Int)

    private fun orientacion(f: File): Int = try {
        ExifInterface(f.absolutePath).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)
    } catch (e: Exception) { ExifInterface.ORIENTATION_NORMAL }

    private fun matriz(o: Int): Matrix? {
        val m = Matrix()
        when (o) {
            ExifInterface.ORIENTATION_ROTATE_90 -> m.postRotate(90f)
            ExifInterface.ORIENTATION_ROTATE_180 -> m.postRotate(180f)
            ExifInterface.ORIENTATION_ROTATE_270 -> m.postRotate(270f)
            ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> m.postScale(-1f, 1f)
            ExifInterface.ORIENTATION_FLIP_VERTICAL -> m.postScale(1f, -1f)
            ExifInterface.ORIENTATION_TRANSPOSE -> { m.postRotate(90f); m.postScale(-1f, 1f) }
            ExifInterface.ORIENTATION_TRANSVERSE -> { m.postRotate(270f); m.postScale(-1f, 1f) }
            else -> return null
        }
        return m
    }

    /** Decodifica con la orientación EXIF aplicada; [maxLado] > 0 reduce de forma eficiente. */
    fun decodificar(f: File, maxLado: Int): Bitmap? {
        val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(f.absolutePath, o)
        if (o.outWidth <= 0) return null
        var s = 1
        if (maxLado > 0) while (max(o.outWidth, o.outHeight) / (s * 2) >= maxLado) s *= 2
        val b = BitmapFactory.decodeFile(f.absolutePath, BitmapFactory.Options().apply { inSampleSize = s }) ?: return null
        val m = matriz(orientacion(f)) ?: return b
        val r = Bitmap.createBitmap(b, 0, 0, b.width, b.height, m, true)
        if (r !== b) b.recycle()
        return r
    }

    /** Dimensiones finales (con orientación aplicada) sin decodificar la imagen. */
    fun dimensiones(f: File): Pair<Int, Int>? {
        val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(f.absolutePath, o)
        if (o.outWidth <= 0) return null
        val girar = when (orientacion(f)) {
            ExifInterface.ORIENTATION_ROTATE_90, ExifInterface.ORIENTATION_ROTATE_270,
            ExifInterface.ORIENTATION_TRANSPOSE, ExifInterface.ORIENTATION_TRANSVERSE -> true
            else -> false
        }
        return if (girar) o.outHeight to o.outWidth else o.outWidth to o.outHeight
    }

    fun elegirTamano(ancho: Int, alto: Int): Pair<Int, Int> {
        val a = ancho.toDouble() / alto
        return TAMANOS.minByOrNull { abs(ln(a / (it.first.toDouble() / it.second))) }!!
    }

    /**
     * Ajusta la foto al lienzo de la API SIN deformarla: la centra y rellena los bordes
     * prolongando los píxeles del borde. Luego se recorta esa zona, así la proporción original se conserva.
     */
    fun preparar(f: File): Preparada {
        val dim = dimensiones(f) ?: throw IllegalStateException("No se pudo leer la imagen")
        val tam = elegirTamano(dim.first, dim.second)
        val src = decodificar(f, max(tam.first, tam.second)) ?: throw IllegalStateException("No se pudo leer la imagen")
        val esc = min(tam.first.toFloat() / src.width, tam.second.toFloat() / src.height)
        val w = (src.width * esc).roundToInt().coerceIn(1, tam.first)
        val h = (src.height * esc).roundToInt().coerceIn(1, tam.second)
        val x = (tam.first - w) / 2
        val y = (tam.second - h) / 2
        val lienzo = Bitmap.createBitmap(tam.first, tam.second, Bitmap.Config.ARGB_8888)
        val c = Canvas(lienzo)
        val area = Rect(x, y, x + w, y + h)
        if (x > 0) {
            c.drawBitmap(src, Rect(0, 0, 1, src.height), Rect(0, y, x, y + h), null)
            c.drawBitmap(src, Rect(src.width - 1, 0, src.width, src.height), Rect(x + w, y, tam.first, y + h), null)
        }
        if (y > 0) {
            c.drawBitmap(src, Rect(0, 0, src.width, 1), Rect(x, 0, x + w, y), null)
            c.drawBitmap(src, Rect(0, src.height - 1, src.width, src.height), Rect(x, y + h, x + w, tam.second), null)
        }
        c.drawBitmap(src, Rect(0, 0, src.width, src.height), area, null)
        src.recycle()
        val bos = ByteArrayOutputStream()
        lienzo.compress(Bitmap.CompressFormat.JPEG, 95, bos)
        lienzo.recycle()
        return Preparada(bos.toByteArray(), tam, area, dim.first, dim.second)
    }

    /** Recorta la zona útil del resultado y la escala a la resolución original. Guarda en el formato de la imagen original. */
    fun guardar(resultado: ByteArray, p: Preparada, destino: File) {
        val r = BitmapFactory.decodeByteArray(resultado, 0, resultado.size) ?: throw IllegalStateException("La API devolvió una imagen ilegible")
        val kx = r.width.toFloat() / p.tam.first
        val ky = r.height.toFloat() / p.tam.second
        val izq = (p.area.left * kx).roundToInt().coerceIn(0, r.width - 1)
        val arr = (p.area.top * ky).roundToInt().coerceIn(0, r.height - 1)
        val anc = (p.area.width() * kx).roundToInt().coerceIn(1, r.width - izq)
        val alt = (p.area.height() * ky).roundToInt().coerceIn(1, r.height - arr)
        val recorte = Bitmap.createBitmap(r, izq, arr, anc, alt)
        val final = if (recorte.width == p.ancho && recorte.height == p.alto) recorte
        else Bitmap.createScaledBitmap(recorte, p.ancho, p.alto, true)
        val ext = destino.extension.lowercase()
        val fmt = when (ext) {
            "png" -> Bitmap.CompressFormat.PNG
            "webp" -> if (android.os.Build.VERSION.SDK_INT >= 30) Bitmap.CompressFormat.WEBP_LOSSY else @Suppress("DEPRECATION") Bitmap.CompressFormat.WEBP
            else -> Bitmap.CompressFormat.JPEG
        }
        destino.parentFile?.mkdirs()
        FileOutputStream(destino).use { final.compress(fmt, 95, it) }
        if (final !== recorte) recorte.recycle()
        if (recorte !== r) r.recycle()
        final.recycle()
    }
}
