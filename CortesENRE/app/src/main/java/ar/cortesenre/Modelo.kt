package ar.cortesenre

enum class Empresa(val nombre: String) { EDENOR("EDENOR"), EDESUR("EDESUR") }

enum class Tension(val etiqueta: String) {
    MEDIA("Media/alta tensión"),
    BAJA("Baja tensión"),
    OTRA("Corte")
}

/** Un punto del mapa de cortes del ENRE (Datos_PaginaWeb.js). */
data class PuntoCorte(
    val lat: Double,
    val lon: Double,
    val codigo: Int,
    val empresa: Empresa?,
    val tension: Tension,
    val titulo: String,
    val partido: String,
    val localidad: String,
    val subestacion: String,
    val alimentador: String,
    val usuarios: Int,
    val normalizacion: String
) {
    /** Clave normalizada del alimentador, comparable con la de las tablas. */
    val claveAlimentador: String get() = Parser.claveAlimentador(alimentador)
}

enum class TipoCorteTabla(val titulo: String) {
    PREVENTIVO("Corte preventivo"),
    PROGRAMADO("Programado por mantenimiento/obras"),
    MEDIA("Interrupción en media tensión"),
    COMUNICADO("Programado por comunicado"),
    BAJA("Interrupción en baja tensión")
}

/** Una fila de las tablas de cortes por distribuidora (data_EDN.js / data_EDS.js). */
data class CorteTabla(
    val tipo: TipoCorteTabla,
    val partido: String,
    val localidad: String,
    val subestacionAlimentador: String,
    val usuarios: Int,
    val normalizacion: String,
    val fecha: String = "",
    val calles: String = ""
) {
    val claveAlimentador: String get() = Parser.claveAlimentador(subestacionAlimentador)
    val subestacion: String get() = Parser.subestacionDeTabla(subestacionAlimentador)
}

data class TablaEmpresa(
    val empresa: Empresa,
    /** null cuando la distribuidora no informa ("N/A"). */
    val sinSuministro: Int?,
    val conSuministro: Int?,
    val ayer: Int?,
    val ultimaActualizacion: String,
    val cortes: List<CorteTabla>
) {
    val noInforma: Boolean get() = sinSuministro == null
}

data class DatosMapa(
    val puntos: List<PuntoCorte>,
    /** Totales del resumen del mapa, por si fallan las tablas. */
    val totales: Map<Empresa, Int>,
    val obtenido: String
)

/** Cortes cercanos agrupados (los puntos de un mismo alimentador de media tensión van juntos). */
data class GrupoCercano(
    val empresa: Empresa?,
    val tension: Tension,
    val titulo: String,
    val partido: String,
    val localidad: String,
    val subestacion: String,
    val alimentador: String,
    val usuariosEnRadio: Int,
    val puntosEnRadio: Int,
    val distanciaKm: Double,
    val normalizacion: String,
    val lat: Double,
    val lon: Double,
    /** Total de usuarios del alimentador según la tabla de la distribuidora, si se conoce. */
    val usuariosAlimentador: Int?
)

data class FallaImportante(
    val empresa: Empresa?,
    val titulo: String,
    val detalle: String,
    val usuarios: Int,
    val distanciaKm: Double?,
    val cercana: Boolean,
    val lat: Double?,
    val lon: Double?
)

data class Reporte(
    val lat: Double,
    val lon: Double,
    val radioKm: Double,
    val cercanos: List<GrupoCercano>,
    val fallas: List<FallaImportante>,
    val tablas: Map<Empresa, TablaEmpresa>,
    val totalesMapa: Map<Empresa, Int>,
    val programadosComunicado: List<Pair<Empresa, CorteTabla>>,
    val obtenido: String,
    val puntos: List<PuntoCorte>
)
