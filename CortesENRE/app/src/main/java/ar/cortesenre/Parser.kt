package ar.cortesenre

import org.json.JSONArray
import org.json.JSONObject

/**
 * Lee los archivos que publica el ENRE para su mapa y sus tablas de cortes.
 * El formato es JavaScript (no JSON), así que se extraen los datos con expresiones regulares.
 */
object Parser {

    private val PUNTO = Regex(
        """\[\s*(-?\d+(?:\.\d+)?)\s*,\s*(-?\d+(?:\.\d+)?)\s*,\s*(\d+)\s*,\s*"((?:[^"\\]|\\.)*)"\s*]"""
    )
    private const val CLAVES =
        "Partido|Localidad|Subestacion|Subestación|Alimentador|Usuarios afectados|Hora estimada de normalizacion|Hora estimada de normalización"
    private val CAMPO = Regex("""($CLAVES)\s*:\s*(.*?)\s*(?=,\s*(?:$CLAVES)\s*:|$)""")
    private val TITULO = Regex("""<b>(.*?)</b>""", RegexOption.IGNORE_CASE)
    private val TAG = Regex("<[^>]*>")
    private val RESUMEN = Regex(
        """(EDENOR|EDESUR)\s*</h3>\s*<p>\s*([\d.,]+|N/A)""",
        RegexOption.IGNORE_CASE
    )
    private val OBTENIDO = Regex("""Informaci[oó]n obtenida el d[ií]a\s*([^<`"]+?)\s*</span>""")

    fun parsearMapa(js: String): DatosMapa {
        val texto = js.removePrefix("\uFEFF")
        val inicio = texto.indexOf("addressPoints").let { if (it < 0) 0 else it }
        val puntos = PUNTO.findAll(texto, inicio).mapNotNull { m ->
            val lat = m.groupValues[1].toDoubleOrNull() ?: return@mapNotNull null
            val lon = m.groupValues[2].toDoubleOrNull() ?: return@mapNotNull null
            if (lat !in -40.0..-30.0 || lon !in -62.0..-55.0) return@mapNotNull null
            punto(lat, lon, m.groupValues[3].toInt(), m.groupValues[4].replace("\\\"", "\""))
        }.toList()

        val totales = mutableMapOf<Empresa, Int>()
        RESUMEN.findAll(texto).forEach { m ->
            val e = Empresa.valueOf(m.groupValues[1].uppercase())
            numero(m.groupValues[2])?.let { totales[e] = it }
        }
        val obtenido = OBTENIDO.find(texto)?.groupValues?.get(1)?.trim().orEmpty()
        return DatosMapa(puntos, totales, obtenido)
    }

    private fun punto(lat: Double, lon: Double, codigo: Int, desc: String): PuntoCorte {
        val titulo = TITULO.find(desc)?.groupValues?.get(1)?.let { limpiar(it) }.orEmpty()
        val plano = limpiar(desc)
        val campos = CAMPO.findAll(plano).associate { m ->
            val k = m.groupValues[1].lowercase()
                .replace("ó", "o")
            k to m.groupValues[2].trim()
        }
        val empresa = when {
            plano.contains("EDENOR", true) -> Empresa.EDENOR
            plano.contains("EDESUR", true) -> Empresa.EDESUR
            codigo % 10 == 1 -> Empresa.EDESUR
            codigo % 10 == 2 -> Empresa.EDENOR
            else -> null
        }
        val tension = when {
            titulo.contains("BAJA", true) -> Tension.BAJA
            titulo.contains("MEDIA", true) || titulo.contains("ALTA", true) -> Tension.MEDIA
            codigo / 10 == 1 -> Tension.MEDIA
            codigo / 10 == 2 -> Tension.BAJA
            else -> Tension.OTRA
        }
        return PuntoCorte(
            lat = lat, lon = lon, codigo = codigo, empresa = empresa, tension = tension,
            titulo = titulo.ifBlank { tension.etiqueta.uppercase() },
            partido = campos["partido"].orEmpty(),
            localidad = campos["localidad"].orEmpty(),
            subestacion = campos["subestacion"].orEmpty(),
            alimentador = campos["alimentador"].orEmpty(),
            usuarios = numero(campos["usuarios afectados"].orEmpty()) ?: 0,
            normalizacion = campos["hora estimada de normalizacion"].orEmpty()
        )
    }

    fun parsearTabla(js: String): TablaEmpresa? {
        val texto = js.removePrefix("\uFEFF")
        val ini = texto.indexOf('{')
        val fin = texto.lastIndexOf('}')
        if (ini < 0 || fin <= ini) return null
        val o = JSONObject(texto.substring(ini, fin + 1))
        val empresa = when (o.optString("empresa").uppercase()) {
            "EDENOR" -> Empresa.EDENOR
            "EDESUR" -> Empresa.EDESUR
            else -> return null
        }
        val cortes = buildList {
            agregar(o.optJSONArray("cortesPreventivos"), TipoCorteTabla.PREVENTIVO)
            agregar(o.optJSONArray("cortesProgramados"), TipoCorteTabla.PROGRAMADO)
            agregar(o.optJSONArray("cortesServicioMedia"), TipoCorteTabla.MEDIA)
            agregar(o.optJSONArray("cortesComunicados"), TipoCorteTabla.COMUNICADO)
            agregar(o.optJSONArray("cortesServicioBaja"), TipoCorteTabla.BAJA)
        }
        return TablaEmpresa(
            empresa = empresa,
            sinSuministro = numero(o.optString("totalUsuariosSinSuministro")),
            conSuministro = numero(o.optString("totalUsuariosConSuministro")),
            ayer = numero(o.optString("totalUsuariosAyer")),
            ultimaActualizacion = o.optString("ultimaActualizacion"),
            cortes = cortes
        )
    }

    private fun MutableList<CorteTabla>.agregar(arr: JSONArray?, tipo: TipoCorteTabla) {
        if (arr == null) return
        for (i in 0 until arr.length()) {
            val c = arr.optJSONObject(i) ?: continue
            val calles = when (val v = c.opt("calles")) {
                is JSONArray -> (0 until v.length()).joinToString(", ") { v.optString(it) }
                null -> ""
                else -> v.toString()
            }
            add(
                CorteTabla(
                    tipo = tipo,
                    partido = c.optString("partido").trim(),
                    localidad = c.optString("localidad").trim(),
                    subestacionAlimentador = c.optString("subestacion_alimentador").trim(),
                    usuarios = numero(c.optString("usuarios")) ?: 0,
                    normalizacion = c.optString("normalizacion").trim(),
                    fecha = c.optString("fecha").trim(),
                    calles = calles.trim()
                )
            )
        }
    }

    /** "23.172" -> 23172; "N/A" o vacío -> null. */
    fun numero(s: String): Int? {
        val d = s.filter { it.isDigit() }
        return if (d.isEmpty()) null else d.toLongOrNull()?.coerceAtMost(Int.MAX_VALUE.toLong())?.toInt()
    }

    /**
     * Normaliza un alimentador para poder cruzar el mapa con las tablas:
     * "R:270-3-36/270-3-36" y "270-SPEGAZZINI / R:270-3-36\270-3-36" -> "270-3-36/270-3-36".
     */
    fun claveAlimentador(s: String): String {
        val i = s.indexOf("R:")
        val base = if (i >= 0) s.substring(i + 2) else s
        return base.replace('\\', '/').replace(" ", "").uppercase()
    }

    /** "38-LURO / R:038-3-37\038-3-37" -> "38-LURO"; "- / R:..." -> "". */
    fun subestacionDeTabla(s: String): String {
        val i = s.indexOf("R:")
        val antes = (if (i >= 0) s.substring(0, i) else s).trim().trimEnd('/').trim()
        return if (antes == "-" || antes.isBlank()) "" else antes
    }

    private fun limpiar(s: String) = TAG.replace(s, "").replace("&nbsp;", " ").trim()
}
