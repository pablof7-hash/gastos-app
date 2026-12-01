package ar.cortesenre

import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.os.Build
import android.os.PowerManager
import android.os.Process
import android.os.SystemClock
import android.view.ViewTreeObserver
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Medición de consumo a pedido (solo corre cuando el usuario la inicia, durante 10 segundos):
 * CPU usada por la app, cuántas veces redibuja la pantalla y temperatura informada por Android.
 */
object Diagnostico {

    private const val SEGUNDOS = 10

    fun medir(a: AppCompatActivity) {
        val dialogo = MaterialAlertDialogBuilder(a)
            .setTitle("Midiendo consumo…")
            .setMessage("Dejá el teléfono quieto $SEGUNDOS segundos, sin tocar la pantalla.")
            .setCancelable(false)
            .show()

        // Cuenta los dibujados reales de la pantalla de la app (no los del diálogo)
        var dibujados = 0
        val contador = ViewTreeObserver.OnDrawListener { dibujados++ }
        val vto = a.window.decorView.viewTreeObserver
        vto.addOnDrawListener(contador)

        val cpu0 = Process.getElapsedCpuTime()
        val t0 = SystemClock.elapsedRealtime()
        val temp0 = temperaturaBateria(a)

        a.lifecycleScope.launch {
            delay(SEGUNDOS * 1000L)
            val t1 = SystemClock.elapsedRealtime()
            val cpu1 = Process.getElapsedCpuTime()
            if (a.window.decorView.viewTreeObserver.isAlive) a.window.decorView.viewTreeObserver.removeOnDrawListener(contador)
            dialogo.dismiss()

            val seg = (t1 - t0) / 1000.0
            val cpuAhora = 100.0 * (cpu1 - cpu0) / (t1 - t0)
            val abierta = t1 - Process.getStartElapsedRealtime()
            val cpuPromedio = 100.0 * cpu1 / abierta
            val fps = dibujados / seg
            val temp1 = temperaturaBateria(a)
            val termico = estadoTermico(a)

            val veredicto = when {
                cpuAhora < 5 && fps < 2 ->
                    "La app está en reposo: casi no usa procesador ni redibuja la pantalla. No debería ser la que calienta el teléfono."
                fps >= 20 ->
                    "La pantalla se está redibujando sin parar: hay algo animándose. Mandame este resultado."
                else ->
                    "La app está usando más procesador de lo esperado. Mandame este resultado."
            }
            val texto = buildString {
                appendLine("Servicios ${BuildConfig.VERSION_NAME} · ${a.javaClass.simpleName.replace("Activity", "")}")
                appendLine("Android ${Build.VERSION.RELEASE} · ${Build.MANUFACTURER} ${Build.MODEL}")
                appendLine()
                appendLine("CPU de la app (últimos $SEGUNDOS s): ${"%.1f".format(cpuAhora)} %")
                appendLine("CPU promedio desde que se abrió (${abierta / 60000} min): ${"%.1f".format(cpuPromedio)} %")
                appendLine("Redibujados de pantalla: ${"%.1f".format(fps)} por segundo")
                if (temp1 != null) appendLine("Batería: ${"%.1f".format(temp1)} °C" + (temp0?.let { " (al empezar: ${"%.1f".format(it)} °C)" } ?: ""))
                if (termico != null) appendLine("Estado térmico de Android: $termico")
                appendLine()
                append(veredicto)
            }
            MaterialAlertDialogBuilder(a)
                .setTitle("Resultado")
                .setMessage(texto)
                .setPositiveButton("Compartir") { _, _ ->
                    a.startActivity(
                        Intent.createChooser(
                            Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, texto),
                            "Compartir resultado"
                        )
                    )
                }
                .setNegativeButton("Cerrar", null)
                .show()
        }
    }

    /** Temperatura de la batería en °C (dato que Android publica; no enciende nada). */
    private fun temperaturaBateria(c: Context): Double? {
        val i = c.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED)) ?: return null
        val t = i.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, Int.MIN_VALUE)
        return if (t == Int.MIN_VALUE) null else t / 10.0
    }

    private fun estadoTermico(c: Context): String? {
        if (Build.VERSION.SDK_INT < 29) return null
        val pm = c.getSystemService(Context.POWER_SERVICE) as PowerManager
        return when (pm.currentThermalStatus) {
            PowerManager.THERMAL_STATUS_NONE -> "normal"
            PowerManager.THERMAL_STATUS_LIGHT -> "leve"
            PowerManager.THERMAL_STATUS_MODERATE -> "moderado"
            PowerManager.THERMAL_STATUS_SEVERE -> "alto"
            PowerManager.THERMAL_STATUS_CRITICAL -> "crítico"
            PowerManager.THERMAL_STATUS_EMERGENCY -> "emergencia"
            PowerManager.THERMAL_STATUS_SHUTDOWN -> "apagado inminente"
            else -> "desconocido"
        }
    }
}
