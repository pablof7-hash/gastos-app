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

    /** Pide una posición actual (GPS o red). Si tarda demasiado usa la última conocida. */
    @SuppressLint("MissingPermission")
    suspend fun actual(ctx: Context): Location? {
        val lm = ctx.getSystemService(Context.LOCATION_SERVICE) as LocationManager
        val proveedores = listOf(LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER)
            .filter { runCatching { lm.isProviderEnabled(it) }.getOrDefault(false) }
        val ultima = proveedores.mapNotNull { runCatching { lm.getLastKnownLocation(it) }.getOrNull() }
            .maxByOrNull { it.time }
        if (proveedores.isEmpty()) return ultima
        // Una posición de hace menos de 2 minutos y precisa sirve sin esperar
        if (ultima != null && System.currentTimeMillis() - ultima.time < 120_000 && ultima.accuracy < 150) return ultima

        val nueva = withTimeoutOrNull(25_000) {
            suspendCancellableCoroutine<Location?> { cont ->
                var pendientes = proveedores.size
                val cancel = CancellationSignal()
                val listeners = mutableListOf<LocationListener>()
                fun recibir(l: Location?) {
                    if (!cont.isActive) return
                    pendientes--
                    if (l != null || pendientes == 0) {
                        cancel.cancel()
                        listeners.forEach { lm.removeUpdates(it) }
                        cont.resume(l)
                    }
                }
                cont.invokeOnCancellation {
                    cancel.cancel()
                    listeners.forEach { lm.removeUpdates(it) }
                }
                for (p in proveedores) {
                    if (Build.VERSION.SDK_INT >= 30) {
                        lm.getCurrentLocation(p, cancel, ctx.mainExecutor) { recibir(it) }
                    } else {
                        // En Android < 11 estos métodos no tienen implementación por defecto
                        val l = object : LocationListener {
                            override fun onLocationChanged(location: Location) = recibir(location)
                            override fun onProviderEnabled(provider: String) {}
                            override fun onProviderDisabled(provider: String) {}
                            @Deprecated("Deprecated in Java")
                            override fun onStatusChanged(provider: String?, status: Int, extras: android.os.Bundle?) {}
                        }
                        listeners += l
                        @Suppress("DEPRECATION")
                        lm.requestSingleUpdate(p, l, Looper.getMainLooper())
                    }
                }
            }
        }
        return nueva ?: ultima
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
