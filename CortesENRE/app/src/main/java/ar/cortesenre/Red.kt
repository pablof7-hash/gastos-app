package ar.cortesenre

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

object Red {
    const val UA = "Mozilla/5.0 (Linux; Android) CortesENRE/1.0"

    init {
        // Sin conexiones persistentes: cada descarga abre su conexión y la cierra al terminar,
        // así no quedan sockets abiertos ni la radio de datos activa después de consultar.
        System.setProperty("http.keepAlive", "false")
    }

    // El ENRE publica los mismos archivos en dos servidores; se prueba el nuevo y luego el viejo.
    private val MAPA = listOf(
        "https://cortes.enre.gov.ar/mapacortes/datos/Datos_PaginaWeb.js",
        "https://www.enre.gov.ar/mapaCortes/datos/Datos_PaginaWeb.js"
    )
    private fun tabla(sigla: String) = listOf(
        "https://cortes.enre.gov.ar/paginacorte/js/data_$sigla.js",
        "https://www.enre.gov.ar/paginacorte/js/data_$sigla.js"
    )

    val GRAFICO = listOf(
        "https://cortes.enre.gov.ar/UFS/index.html",
        "https://www.enre.gov.ar/Graficos/UFS/index.html"
    )
    val MAPA_OFICIAL = listOf(
        "https://cortes.enre.gov.ar/mapacortes/index.html",
        "https://www.enre.gov.ar/mapaCortes/index.html"
    )
    val TABLA_EDENOR = listOf(
        "https://cortes.enre.gov.ar/paginacorte/tabla_cortes_edenor.html",
        "https://www.enre.gov.ar/paginacorte/tabla_cortes_edenor.html"
    )
    val TABLA_EDESUR = listOf(
        "https://cortes.enre.gov.ar/paginacorte/tabla_cortes_edesur.html",
        "https://www.enre.gov.ar/paginacorte/tabla_cortes_edesur.html"
    )

    fun get(url: String, headers: Map<String, String> = emptyMap()): String {
        val c = URL(url).openConnection() as HttpURLConnection
        try {
            c.connectTimeout = 10_000
            c.readTimeout = 15_000
            c.useCaches = false
            c.setRequestProperty("Connection", "close")
            c.setRequestProperty("User-Agent", UA)
            c.setRequestProperty("Cache-Control", "no-cache")
            headers.forEach { (k, v) -> c.setRequestProperty(k, v) }
            if (c.responseCode !in 200..299) throw IOException("HTTP ${c.responseCode} en $url")
            return c.inputStream.use { it.readBytes() }.toString(Charsets.UTF_8).removePrefix("\uFEFF")
        } finally {
            c.disconnect()
        }
    }

    private fun primero(urls: List<String>): String {
        var error: Exception? = null
        for (u in urls) {
            try {
                return get("$u?v=${System.currentTimeMillis()}")
            } catch (e: Exception) {
                error = e
            }
        }
        throw error ?: IOException("Sin datos")
    }

    class Datos(val mapa: DatosMapa, val tablas: Map<Empresa, TablaEmpresa>)

    /** Descarga el mapa y las dos tablas en paralelo. El mapa es obligatorio; las tablas, opcionales. */
    suspend fun descargar(): Datos = withContext(Dispatchers.IO) {
        coroutineScope {
            val mapa = async { Parser.parsearMapa(primero(MAPA)) }
            val tablas = listOf("EDN", "EDS").map { s ->
                async { runCatching { Parser.parsearTabla(primero(tabla(s))) }.getOrNull() }
            }
            val m = mapa.await()
            Datos(m, tablas.mapNotNull { it.await() }.associateBy { it.empresa })
        }
    }
}
