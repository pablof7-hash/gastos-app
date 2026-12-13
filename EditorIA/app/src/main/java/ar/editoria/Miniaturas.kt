package ar.editoria

import android.graphics.Bitmap
import android.os.Handler
import android.os.Looper
import android.util.LruCache
import android.widget.ImageView
import java.io.File
import java.util.concurrent.Executors

/** Carga de miniaturas en segundo plano con caché en memoria. */
object Miniaturas {
    private val cache = object : LruCache<String, Bitmap>((Runtime.getRuntime().maxMemory() / 6).toInt()) {
        override fun sizeOf(k: String, v: Bitmap) = v.byteCount
    }
    private val pool = Executors.newFixedThreadPool(2)
    private val main = Handler(Looper.getMainLooper())

    fun cargar(f: File, vista: ImageView) {
        val clave = f.absolutePath + f.lastModified()
        vista.tag = clave
        val c = cache.get(clave)
        if (c != null) { vista.setImageBitmap(c); return }
        vista.setImageDrawable(null)
        pool.execute {
            val b = try { Imagen.decodificar(f, 320) } catch (e: Throwable) { null } ?: return@execute
            cache.put(clave, b)
            main.post { if (vista.tag == clave) vista.setImageBitmap(b) }
        }
    }
}
