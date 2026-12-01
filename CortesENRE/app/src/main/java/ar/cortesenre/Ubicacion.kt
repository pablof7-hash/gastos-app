package ar.cortesenre

import android.content.Context
import android.location.Geocoder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import java.net.URLEncoder
import java.util.Locale

data class Lugar(val lat: Double, val lon: Double, val descripcion: String)

/** Coordenadas a partir de una dirección escrita, por internet. La app no usa el GPS ni pide permiso de ubicación. */
object Ubicacion {

    // Rectángulo aproximado del AMBA (área de EDENOR y EDESUR) para orientar la búsqueda de direcciones
    private const val SUR = -35.3
    private const val OESTE = -59.4
    private const val NORTE = -34.1
    private const val ESTE = -57.8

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
}
