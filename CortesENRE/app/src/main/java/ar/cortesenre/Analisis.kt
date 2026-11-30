package ar.cortesenre

import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

object Analisis {

    /** Un alimentador con al menos esta cantidad de usuarios sin luz se considera falla importante. */
    const val UMBRAL_ALIMENTADOR = 1000
    /** Una subestación con esta cantidad de alimentadores fuera de servicio se considera falla importante. */
    const val UMBRAL_ALIMENTADORES_SUBESTACION = 3
    /** Total de usuarios sin luz de una distribuidora a partir del cual se avisa de corte masivo. */
    const val UMBRAL_MASIVO = 50_000
    /** Distancia hasta la que una falla importante se marca "cerca tuyo". */
    const val RADIO_FALLA_CERCANA_KM = 5.0

    fun distanciaKm(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
        val r = 6371.0
        val dLat = Math.toRadians(lat2 - lat1)
        val dLon = Math.toRadians(lon2 - lon1)
        val a = sin(dLat / 2).pow(2) +
            cos(Math.toRadians(lat1)) * cos(Math.toRadians(lat2)) * sin(dLon / 2).pow(2)
        return 2 * r * asin(min(1.0, sqrt(a)))
    }

    fun analizar(
        lat: Double,
        lon: Double,
        radioKm: Double,
        mapa: DatosMapa,
        tablas: Map<Empresa, TablaEmpresa>,
        obtenido: String
    ): Reporte {
        val dist = mapa.puntos.associateWith { distanciaKm(lat, lon, it.lat, it.lon) }

        // Usuarios totales por alimentador según las tablas (más completas que el mapa)
        val totalPorAlimentador = HashMap<Pair<Empresa, String>, Int>()
        tablas.values.forEach { t ->
            t.cortes.filter { it.tipo != TipoCorteTabla.BAJA && it.tipo != TipoCorteTabla.COMUNICADO }
                .groupBy { it.claveAlimentador }
                .forEach { (k, l) -> if (k.isNotBlank()) totalPorAlimentador[t.empresa to k] = l.sumOf { it.usuarios } }
        }

        val cercanos = mapa.puntos.filter { dist.getValue(it) <= radioKm }
            .groupBy { p ->
                if (p.tension == Tension.MEDIA && p.claveAlimentador.isNotBlank())
                    "${p.empresa}|${p.claveAlimentador}"
                else "${p.lat},${p.lon},${p.codigo},${p.localidad}"
            }
            .map { (_, ps) ->
                val cerca = ps.minBy { dist.getValue(it) }
                val norm = ps.map { it.normalizacion }
                    .firstOrNull { it.isNotBlank() && !it.equals("Sin datos", true) }
                    ?: cerca.normalizacion
                GrupoCercano(
                    empresa = cerca.empresa,
                    tension = cerca.tension,
                    titulo = cerca.titulo,
                    partido = cerca.partido,
                    localidad = ps.map { it.localidad }.filter { it.isNotBlank() }.distinct().joinToString(", "),
                    subestacion = cerca.subestacion,
                    alimentador = cerca.alimentador,
                    usuariosEnRadio = ps.sumOf { it.usuarios },
                    puntosEnRadio = ps.size,
                    distanciaKm = dist.getValue(cerca),
                    normalizacion = norm,
                    lat = cerca.lat,
                    lon = cerca.lon,
                    usuariosAlimentador = cerca.empresa?.let { totalPorAlimentador[it to cerca.claveAlimentador] }
                )
            }
            .sortedBy { it.distanciaKm }

        val fallas = fallas(lat, lon, mapa, tablas, dist)
        val comunicados = tablas.values.flatMap { t ->
            t.cortes.filter { it.tipo == TipoCorteTabla.COMUNICADO || it.tipo == TipoCorteTabla.PREVENTIVO }
                .map { t.empresa to it }
        }
        return Reporte(lat, lon, radioKm, cercanos, fallas, tablas, mapa.totales, comunicados, obtenido, mapa.puntos)
    }

    private fun fallas(
        lat: Double,
        lon: Double,
        mapa: DatosMapa,
        tablas: Map<Empresa, TablaEmpresa>,
        dist: Map<PuntoCorte, Double>
    ): List<FallaImportante> {
        val out = mutableListOf<FallaImportante>()

        fun masCercano(empresa: Empresa, filtro: (PuntoCorte) -> Boolean): PuntoCorte? =
            mapa.puntos.filter { it.empresa == empresa && filtro(it) }.minByOrNull { dist.getValue(it) }

        fun agregar(empresa: Empresa, titulo: String, detalle: String, usuarios: Int, p: PuntoCorte?) {
            val d = p?.let { dist.getValue(it) }
            out += FallaImportante(
                empresa, titulo, detalle, usuarios, d,
                cercana = d != null && d <= RADIO_FALLA_CERCANA_KM,
                lat = p?.lat, lon = p?.lon
            )
        }

        for (e in Empresa.values()) {
            val t = tablas[e]
            // Distribuidora que no informa al ENRE
            if (t != null && t.noInforma) {
                out += FallaImportante(
                    e, "$e no está informando sus cortes",
                    "El ENRE indica que la distribuidora no actualiza la información (N/A). Los datos de $e pueden estar incompletos.",
                    0, null, cercana = false, lat = null, lon = null
                )
            }
            // Corte masivo
            val total = t?.sinSuministro ?: mapa.totales[e]
            if (total != null && total >= UMBRAL_MASIVO) {
                val ayer = t?.ayer?.let { " (ayer: ${fmt(it)})" }.orEmpty()
                out += FallaImportante(
                    e, "Corte masivo en $e", "${fmt(total)} usuarios sin suministro en toda el área$ayer.",
                    total, null, cercana = false, lat = null, lon = null
                )
            }

            // Alimentadores con muchos usuarios y subestaciones con varios alimentadores caídos
            data class Alim(val clave: String, val subestacion: String, val usuarios: Int,
                            val localidades: List<String>, val partido: String, val normalizacion: String, val tipo: String)

            val alims: List<Alim> = if (t != null && t.cortes.isNotEmpty()) {
                t.cortes.filter { it.tipo != TipoCorteTabla.BAJA && it.tipo != TipoCorteTabla.COMUNICADO && it.claveAlimentador.isNotBlank() }
                    .groupBy { it.claveAlimentador }
                    .map { (k, l) ->
                        Alim(k, l.first().subestacion, l.sumOf { it.usuarios },
                            l.map { it.localidad }.distinct(), l.first().partido,
                            l.map { it.normalizacion }.firstOrNull { it.isNotBlank() }.orEmpty(),
                            l.first().tipo.titulo)
                    }
            } else {
                mapa.puntos.filter { it.empresa == e && it.tension == Tension.MEDIA && it.claveAlimentador.isNotBlank() }
                    .groupBy { it.claveAlimentador }
                    .map { (k, l) ->
                        Alim(k, l.first().subestacion, l.sumOf { it.usuarios },
                            l.map { it.localidad }.distinct(), l.first().partido,
                            l.map { it.normalizacion }.firstOrNull { it.isNotBlank() && !it.equals("Sin datos", true) }.orEmpty(),
                            Tension.MEDIA.etiqueta)
                    }
            }

            alims.filter { it.usuarios >= UMBRAL_ALIMENTADOR }.forEach { a ->
                val p = masCercano(e) { it.claveAlimentador == a.clave }
                val sub = if (a.subestacion.isNotBlank()) "Subestación ${a.subestacion} · " else ""
                agregar(
                    e, "${fmt(a.usuarios)} usuarios sin luz en ${a.localidades.take(3).joinToString(", ")}",
                    "$sub${a.tipo} · ${a.partido} · Alimentador ${a.clave}" +
                        (if (a.normalizacion.isNotBlank()) " · Normalización estimada: ${a.normalizacion}" else ""),
                    a.usuarios, p
                )
            }

            alims.filter { it.subestacion.isNotBlank() }
                .groupBy { it.subestacion }
                .filter { (_, l) -> l.size >= UMBRAL_ALIMENTADORES_SUBESTACION }
                .forEach { (sub, l) ->
                    val claves = l.map { it.clave }.toSet()
                    val p = masCercano(e) { it.claveAlimentador in claves }
                    val usuarios = l.sumOf { it.usuarios }
                    agregar(
                        e, "Posible falla en subestación $sub",
                        "${l.size} alimentadores fuera de servicio · ${fmt(usuarios)} usuarios · " +
                            l.flatMap { it.localidades }.distinct().take(5).joinToString(", "),
                        usuarios, p
                    )
                }
        }
        return out.sortedWith(
            compareByDescending<FallaImportante> { it.cercana }
                .thenByDescending { it.usuarios }
        )
    }

    fun fmt(n: Int): String = "%,d".format(n).replace(',', '.')

    /** 2.0 -> "2", 1.5 -> "1,5" */
    fun fmtRadio(km: Double): String =
        if (km % 1.0 == 0.0) km.toInt().toString() else km.toString().replace('.', ',')

    fun fmtKm(km: Double): String =
        if (km < 1) "${(km * 1000).toInt() / 10 * 10} m" else "%.1f km".format(km).replace('.', ',')
}
