package ar.cortesenre

import android.content.Intent
import android.os.Bundle
import android.view.View
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import ar.cortesenre.databinding.ActivityInicioBinding
import com.google.android.material.color.MaterialColors
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/** Pantalla inicial: se escribe una dirección, se obtienen sus coordenadas por internet y se abren los servicios. La app no usa el GPS. */
class InicioActivity : AppCompatActivity() {

    private lateinit var b: ActivityInicioBinding
    private val prefs by lazy { getSharedPreferences("cortes", MODE_PRIVATE) }
    private var trabajo: Job? = null
    private var ultimoAtras = 0L
    private var saliendo = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        b = ActivityInicioBinding.inflate(layoutInflater)
        setContentView(b.root)

        b.acerca.setOnClickListener { Dialogos.acercaDe(this) }

        b.direccion.setText(prefs.getString("direccion", ""))
        b.consultar.setOnClickListener { buscarDireccion() }
        mostrarRecientes()
        b.direccion.setOnEditorActionListener { _, action, _ ->
            if (action == EditorInfo.IME_ACTION_SEARCH) { buscarDireccion(); true } else false
        }

        // Para salir hay que presionar "atrás" dos veces seguidas
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                val ahora = System.currentTimeMillis()
                if (ahora - ultimoAtras < 2000) {
                    saliendo = true
                    finishAndRemoveTask()
                } else {
                    ultimoAtras = ahora
                    Toast.makeText(this@InicioActivity, "Presioná atrás otra vez para salir", Toast.LENGTH_SHORT).show()
                }
            }
        })
    }

    /**
     * Al salir de la pantalla (otra app, pantalla apagada) se cancela lo que esté en curso:
     * la búsqueda de la dirección. No queda nada corriendo.
     */
    override fun onStop() {
        super.onStop()
        if (trabajo?.isActive == true) {
            trabajo?.cancel()
            cargando(false)
            mostrarEstado("Búsqueda cancelada al salir de la app. Volvé a tocar el botón para buscar.", error = false)
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        // Salida con doble "atrás": se termina el proceso para que no quede ningún hilo de la app.
        if (saliendo) android.os.Process.killProcess(android.os.Process.myPid())
    }

    /** Últimas direcciones consultadas (hasta 3): tocar una abre los servicios sin volver a buscarla. */
    private fun mostrarRecientes() {
        val lista = Recientes.leer(prefs)
        b.listaRecientes.removeAllViews()
        b.panelRecientes.visibility = if (lista.isEmpty()) View.GONE else View.VISIBLE
        lista.forEach { r ->
            val v = ar.cortesenre.databinding.ItemRecienteBinding.inflate(layoutInflater, b.listaRecientes, false)
            v.texto.text = r.descripcion
            v.card.setOnClickListener { abrirServicios(r.lat, r.lon, r.descripcion) }
            b.listaRecientes.addView(v.root)
        }
    }

    private fun buscarDireccion() {
        val texto = b.direccion.text?.toString()?.trim().orEmpty()
        if (texto.length < 3) {
            b.direccionLayout.error = "Escribí una dirección"
            return
        }
        b.direccionLayout.error = null
        (getSystemService(INPUT_METHOD_SERVICE) as InputMethodManager).hideSoftInputFromWindow(b.direccion.windowToken, 0)
        trabajo?.cancel()
        trabajo = lifecycleScope.launch {
            cargando(true, "Buscando la dirección…")
            val lugar = Ubicacion.buscarDireccion(this@InicioActivity, texto)
            cargando(false)
            if (lugar == null) {
                mostrarEstado("No se encontró \"$texto\". Probá agregando la localidad, por ejemplo: \"Av. Rivadavia 5000, CABA\".")
                return@launch
            }
            prefs.edit().putString("direccion", texto).apply()
            Recientes.agregar(prefs, lugar)
            mostrarRecientes()
            abrirServicios(lugar.lat, lugar.lon, lugar.descripcion)
        }
    }

    private fun abrirServicios(lat: Double, lon: Double, lugar: String) {
        startActivity(
            Intent(this, MainActivity::class.java)
                .putExtra(MainActivity.EXTRA_LAT, lat)
                .putExtra(MainActivity.EXTRA_LON, lon)
                .putExtra(MainActivity.EXTRA_LUGAR, lugar)
        )
    }

    private fun cargando(si: Boolean, msg: String? = null) {
        b.progreso.visibility = if (si) View.VISIBLE else View.GONE
        b.consultar.isEnabled = !si
        if (msg != null) mostrarEstado(msg, error = false) else b.estado.visibility = View.GONE
    }

    private fun mostrarEstado(msg: String, error: Boolean = true) {
        b.estado.text = msg
        b.estado.setTextColor(
            if (error) ContextCompat.getColor(this, R.color.falla)
            else MaterialColors.getColor(b.estado, com.google.android.material.R.attr.colorOnSurfaceVariant)
        )
        b.estado.visibility = View.VISIBLE
    }
}

/** Direcciones consultadas hace poco, guardadas en el teléfono. */
object Recientes {
    private const val CLAVE = "recientes"
    private const val MAX = 3

    fun leer(prefs: android.content.SharedPreferences): List<Lugar> = runCatching {
        val a = org.json.JSONArray(prefs.getString(CLAVE, "[]"))
        (0 until a.length()).map {
            val o = a.getJSONObject(it)
            Lugar(o.getDouble("lat"), o.getDouble("lon"), o.getString("d"))
        }
    }.getOrDefault(emptyList())

    fun agregar(prefs: android.content.SharedPreferences, l: Lugar) {
        val lista = (listOf(l) + leer(prefs).filter { it.descripcion != l.descripcion }).take(MAX)
        val a = org.json.JSONArray()
        lista.forEach { a.put(org.json.JSONObject().put("lat", it.lat).put("lon", it.lon).put("d", it.descripcion)) }
        prefs.edit().putString(CLAVE, a.toString()).apply()
    }
}

object Dialogos {
    fun acercaDe(a: AppCompatActivity) {
        MaterialAlertDialogBuilder(a)
            .setTitle("Servicios ${BuildConfig.VERSION_NAME}")
            .setMessage(
                "Estado de la luz, el agua y el gas en el AMBA para la dirección que escribas. La app no usa el GPS: las coordenadas se obtienen por internet a partir de la dirección.\n\n" +
                    "Luz: cortes de EDENOR y EDESUR con los datos públicos del ENRE. Se considera falla importante:\n" +
                    "• un alimentador con ${Analisis.fmt(Analisis.UMBRAL_ALIMENTADOR)} usuarios o más sin luz\n" +
                    "• una subestación con ${Analisis.UMBRAL_ALIMENTADORES_SUBESTACION} alimentadores o más fuera de servicio\n" +
                    "• más de ${Analisis.fmt(Analisis.UMBRAL_MASIVO)} usuarios sin luz en una distribuidora\n" +
                    "• una distribuidora que no informa sus cortes\n" +
                    "Se marcan \"cerca tuyo\" las que están a menos de ${Analisis.RADIO_FALLA_CERCANA_KM.toInt()} km.\n\n" +
                    "Agua y gas: AySA, MetroGAS y Naturgy BAN no publican mapas de cortes, así que la app muestra " +
                    "qué empresa te corresponde según la dirección (por partido) y sus contactos de emergencia, " +
                    "y permite consultar en AySA si tu cuenta tiene un corte.\n\n" +
                    "App no oficial. Compilada el ${BuildConfig.BUILD_DATE}."
            )
            .setPositiveButton("OK", null)
            .setNeutralButton("Medir consumo") { _, _ -> Diagnostico.medir(a) }
            .show()
    }
}
