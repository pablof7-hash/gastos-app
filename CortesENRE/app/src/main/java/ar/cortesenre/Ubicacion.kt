package ar.cortesenre

import android.annotation.SuppressLint
import android.content.Context
import android.location.Geocoder
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Build
import android.os.CancellationSignal
import android.os.Looper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONArray
import org.json.JSONObject
import java.net.URLEncoder
import java.util.Locale
import kotlin.coroutines.resume

data class Lugar(val lat: Double, val lon: Double, val descripcion: String)

object Ubicacion {

    // Rectángulo aproximado del AMBA (área de EDENOR y EDESUR) para orientar la búsqueda de direcciones
    private const val SUR = -35.3
    private const val OESTE = -59.4
    private const val NORTE = -34.1
    private const val ESTE = -57.8

    fun gpsActivado(ctx: Context): Boolean {
        val lm = ctx.getSystemService(Context.LOCATION_SERVICE) as LocationManager
        return lm.isProviderEnabled(LocationManager.GPS_PROVIDER) ||
            lm.isProviderEnabled(LocationManager.NETWORK_PROVIDER)
    }

    /**
     * Pide una posición, buscando gastar la menor batería posible:
     * 1. Si hay una posición reciente (menos de 5 min) y suficiente para un radio de 1 a 5 km, la usa sin encender nada.
     * 2. Si no, pide una a la red (wifi/antenas), que consume muy poco (hasta 8 s).
     * 3. Solo si la red no da una posición útil enciende el GPS, por un máximo de 15 s, y lo apaga apenas obtiene una.
     */
    @SuppressLint("MissingPermission")
    suspend fun actual(ctx: Context): Location? {
        val lm = ctx.getSystemService(Context.LOCATION_SERVICE) as LocationManager
        fun activo(p: String) = runCatching { lm.isProviderEnabled(p) }.getOrDefault(false)
        val ultima = listOf(LocationManager.NETWORK_PROVIDER, LocationManager.GPS_PROVIDER)
            .filter { activo(it) }
            .mapNotNull { runCatching { lm.getLastKnownLocation(it) }.getOrNull() }
            .maxByOrNull { it.time }
        if (ultima != null && System.currentTimeMillis() - ultima.time < 5 * 60_000 && ultima.accuracy <= PRECISION_UTIL) return ultima

        var mejor: Location? = ultima
        if (activo(LocationManager.NETWORK_PROVIDER)) {
            val red = pedir(ctx, lm, LocationManager.NETWORK_PROVIDER, 8_000)
            if (red != null && red.accuracy <= PRECISION_UTIL) return red
            if (red != null) mejor = red
        }
        if (activo(LocationManager.GPS_PROVIDER)) {
            pedir(ctx, lm, LocationManager.GPS_PROVIDER, 15_000)?.let { return it }
        }
        return mejor
    }

    /** Precisión suficiente (en metros) para buscar cortes en un radio de 1 a 5 km. */
    private const val PRECISION_UTIL = 500f

    /** Una sola posición de un proveedor; se cancela (y deja de consumir) al recibirla o al vencer el tiempo. */
    @SuppressLint("MissingPermission")
    private suspend fun pedir(ctx: Context, lm: LocationManager, proveedor: String, maxMs: Long): Location? =
        withTimeoutOrNull(maxMs) {
            suspendCancellableCoroutine<Location?> { cont ->
                val cancel = CancellationSignal()
                var listener: LocationListener? = null
                fun terminar() {
                    cancel.cancel()
                    listener?.let { lm.removeUpdates(it) }
                }
                cont.invokeOnCancellation { terminar() }
                fun recibir(l: Location?) {
                    if (!cont.isActive) return
                    terminar()
                    cont.resume(l)
                }
                if (Build.VERSION.SDK_INT >= 30) {
                    lm.getCurrentLocation(proveedor, cancel, ctx.mainExecutor) { recibir(it) }
                } else {
                    // En Android < 11 estos métodos no tienen implementación por defecto
                    val l = object : LocationListener {
                        override fun onLocationChanged(location: Location) = recibir(location)
                        override fun onProviderEnabled(provider: String) {}
                        override fun onProviderDisabled(provider: String) {}
                        @Deprecated("Deprecated in Java")
                        override fun onStatusChanged(provider: String?, status: Int, extras: android.os.Bundle?) {}
                    }
                    listener = l
                    @Suppress("DEPRECATION")
                    lm.requestSingleUpdate(proveedor, l, Looper.getMainLooper())
                }
            }
        }

    /** Convierte una dirección escrita en coordenadas (Geocoder del teléfono y, si falla, OpenStreetMap). */
    suspend fun buscarDireccion(ctx: Context, texto: String): Lugar? = withContext(Dispatchers.IO) {
        conGeocoder(ctx, texto) ?: conNominatim(texto)
    }

    @Suppress("DEPRECATION")
    private fun conGeocoder(ctx: Context, texto: String): Lugar? {
        if (!Geocoder.isPresent()) return null
        return runCatching {
            val g = Geocoder(ctx, Locale("es", "AR"))
            val r = g.getFromLocationName(texto, 1, SUR, OESTE, NORTE, ESTE)?.firstOrNull()
                ?: g.getFromLocationName("$texto, Argentina", 1)?.firstOrNull()
            r?.let { a ->
                val desc = (0..a.maxAddressLineIndex).mapNotNull { a.getAddressLine(it) }.joinToString(", ")
                Lugar(a.latitude, a.longitude, desc.ifBlank { texto })
            }
        }.getOrNull()
    }

    private fun conNominatim(texto: String): Lugar? = runCatching {
        val q = URLEncoder.encode(texto, "UTF-8")
        val url = "https://nominatim.openstreetmap.org/search?format=json&limit=1&countrycodes=ar" +
            "&accept-language=es&viewbox=$OESTE,$NORTE,$ESTE,$SUR&bounded=0&q=$q"
        val arr = JSONArray(Red.get(url))
        if (arr.length() == 0) null else arr.getJSONObject(0).let {
            Lugar(it.getString("lat").toDouble(), it.getString("lon").toDouble(), it.optString("display_name", texto))
        }
    }.getOrNull()

    /** Dirección aproximada de unas coordenadas, para mostrar dónde se está consultando. */
    @Suppress("DEPRECATION")
    suspend fun direccionDe(ctx: Context, lat: Double, lon: Double): String? = withContext(Dispatchers.IO) {
        val geo = if (Geocoder.isPresent()) runCatching {
            Geocoder(ctx, Locale("es", "AR")).getFromLocation(lat, lon, 1)?.firstOrNull()?.getAddressLine(0)
        }.getOrNull() else null
        geo ?: runCatching {
            val o = JSONObject(
                Red.get("https://nominatim.openstreetmap.org/reverse?format=json&accept-language=es&lat=$lat&lon=$lon&zoom=17")
            )
            o.optString("display_name").ifBlank { null }
        }.getOrNull()
    }
}
