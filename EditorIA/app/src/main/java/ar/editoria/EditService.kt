package ar.editoria

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.MediaScannerConnection
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

/** Ejecuta el lote en primer plano para que siga aunque se cierre o minimice la pantalla. */
class EditService : Service() {
    private var lock: PowerManager.WakeLock? = null

    override fun onBind(i: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACCION_CANCELAR) {
            Trabajo.cancelar()
            return START_NOT_STICKY
        }
        if (!Trabajo.activo) { stopSelf(); return START_NOT_STICKY }
        crearCanal()
        val n = notif("Preparando…", 0, Trabajo.items.size, true)
        if (Build.VERSION.SDK_INT >= 29) startForeground(ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        else startForeground(ID, n)
        lock = (getSystemService(Context.POWER_SERVICE) as PowerManager)
            .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "editoria:lote").apply { acquire(6 * 60 * 60 * 1000L) }
        Thread { ejecutar() }.start()
        return START_NOT_STICKY
    }

    private fun ejecutar() {
        val prefs = Prefs(this)
        val clave = prefs.apiKey
        val modelo = prefs.modelo
        val calidad = prefs.calidad
        val prompt = Trabajo.prompt
        val origen = Trabajo.origen!!
        val salida = Archivos.salida(origen)
        val items = Trabajo.items
        val siguiente = AtomicInteger(0)
        val pool = Executors.newFixedThreadPool(prefs.paralelo)
        repeat(prefs.paralelo) {
            pool.execute {
                while (true) {
                    val i = siguiente.getAndIncrement()
                    if (i >= items.size) break
                    val it = items[i]
                    if (Trabajo.cancelado) { it.estado = Estado.CANCELADA; Trabajo.notificar(); continue }
                    it.estado = Estado.EDITANDO
                    Trabajo.notificar()
                    avisar(it.archivo.name)
                    try {
                        val p = Imagen.preparar(it.archivo)
                        val res = OpenAi.editar(clave, modelo, calidad, prompt, p, it.archivo.name)
                        val destino = Archivos.destino(salida, it.archivo.name)
                        Imagen.guardar(res, p, destino)
                        MediaScannerConnection.scanFile(this, arrayOf(destino.absolutePath), null, null)
                        it.estado = Estado.OK
                    } catch (e: ApiError) {
                        if (e.codigo == -1) { it.estado = Estado.CANCELADA } else { it.estado = Estado.ERROR; it.mensaje = e.message ?: "Error" }
                    } catch (e: OutOfMemoryError) {
                        it.estado = Estado.ERROR; it.mensaje = "Sin memoria: la imagen es demasiado grande"
                    } catch (e: Exception) {
                        it.estado = Estado.ERROR; it.mensaje = e.message ?: e.javaClass.simpleName
                    }
                    Trabajo.notificar()
                    avisar(null)
                }
            }
        }
        pool.shutdown()
        pool.awaitTermination(7, TimeUnit.HOURS)
        Trabajo.activo = false
        Trabajo.notificar()
        stopForeground(STOP_FOREGROUND_REMOVE)
        val ok = Trabajo.correctos(); val er = Trabajo.errores()
        val txt = (if (Trabajo.cancelado) "Cancelado. " else "") + "$ok editada(s)" + if (er > 0) ", $er con error" else ""
        (getSystemService(NOTIFICATION_SERVICE) as NotificationManager).notify(ID + 1, notif(txt, 0, 0, false, "Editor IA", fin = true))
        lock?.let { if (it.isHeld) it.release() }
        stopSelf()
    }

    private fun avisar(nombre: String?) {
        val total = Trabajo.items.size
        val h = Trabajo.hechos()
        val t = if (Trabajo.cancelado) "Cancelando…" else "Editando ${minOf(h + 1, total)} de $total" + (nombre?.let { " · $it" } ?: "")
        (getSystemService(NOTIFICATION_SERVICE) as NotificationManager).notify(ID, notif(t, h, total, true))
    }

    private fun crearCanal() {
        if (Build.VERSION.SDK_INT >= 26) {
            val nm = getSystemService(NOTIFICATION_SERVICE) as NotificationManager
            nm.createNotificationChannel(NotificationChannel(CANAL, "Edición de imágenes", NotificationManager.IMPORTANCE_LOW))
        }
    }

    private fun notif(texto: String, h: Int, total: Int, enCurso: Boolean, titulo: String = "Editando imágenes", fin: Boolean = false): Notification {
        val abrir = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val b = if (Build.VERSION.SDK_INT >= 26) Notification.Builder(this, CANAL) else @Suppress("DEPRECATION") Notification.Builder(this)
        b.setSmallIcon(android.R.drawable.stat_sys_upload).setContentTitle(titulo).setContentText(texto)
            .setContentIntent(abrir).setOnlyAlertOnce(true).setOngoing(enCurso).setAutoCancel(fin)
        if (enCurso) {
            b.setProgress(total.coerceAtLeast(1), h, total == 0)
            val c = PendingIntent.getService(this, 1, Intent(this, EditService::class.java).setAction(ACCION_CANCELAR), PendingIntent.FLAG_IMMUTABLE)
            b.addAction(Notification.Action.Builder(null, "Cancelar", c).build())
        }
        return b.build()
    }

    companion object {
        const val CANAL = "lote"
        const val ID = 41
        const val ACCION_CANCELAR = "ar.editoria.CANCELAR"

        fun iniciar(ctx: Context, items: List<Item>, prompt: String, origen: java.io.File) {
            Trabajo.items = items
            Trabajo.prompt = prompt
            Trabajo.origen = origen
            Trabajo.cancelado = false
            Trabajo.activo = true
            val i = Intent(ctx, EditService::class.java)
            if (Build.VERSION.SDK_INT >= 26) ctx.startForegroundService(i) else ctx.startService(i)
        }
    }
}
