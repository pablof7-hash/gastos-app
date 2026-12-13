package ar.editoria

import android.os.Handler
import android.os.Looper
import java.io.File
import java.net.HttpURLConnection
import java.util.concurrent.ConcurrentHashMap

enum class Estado { PENDIENTE, EDITANDO, OK, ERROR, CANCELADA }

class Item(val archivo: File) {
    @Volatile var estado = Estado.PENDIENTE
    @Volatile var mensaje = ""
}

/** Estado compartido entre la pantalla y el servicio que ejecuta el lote. */
object Trabajo {
    private val main = Handler(Looper.getMainLooper())

    @Volatile var items: List<Item> = emptyList()
    @Volatile var activo = false
    @Volatile var cancelado = false
    @Volatile var prompt = ""
    @Volatile var origen: File? = null
    val conexiones: MutableSet<HttpURLConnection> = ConcurrentHashMap.newKeySet()

    /** Se invoca siempre en el hilo principal. */
    @Volatile var alCambiar: (() -> Unit)? = null

    fun notificar() { main.post { alCambiar?.invoke() } }

    fun hechos() = items.count { it.estado == Estado.OK || it.estado == Estado.ERROR || it.estado == Estado.CANCELADA }
    fun correctos() = items.count { it.estado == Estado.OK }
    fun errores() = items.count { it.estado == Estado.ERROR }

    fun cancelar() {
        cancelado = true
        conexiones.toList().forEach { try { it.disconnect() } catch (_: Exception) {} }
    }
}
