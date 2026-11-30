package ar.cortesenre

import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.cos
import kotlin.math.min

enum class TipoContacto { TELEFONO, WHATSAPP }

data class Contacto(val etiqueta: String, val numero: String, val tipo: TipoContacto)

data class Prestador(val nombre: String, val nota: String, val contactos: List<Contacto>)

/** Qué empresa presta cada servicio en una ubicación del AMBA. null = no se pudo determinar. */
data class Zona(
    val partido: String?,
    val luz: Prestador?,
    val gas: Prestador?,
    /** true si AySA presta servicio en el partido; null si no se sabe. */
    val aysa: Boolean?
)

object Contactos {
    private fun tel(e: String, n: String) = Contacto(e, n, TipoContacto.TELEFONO)
    private fun wa(e: String, n: String) = Contacto(e, n, TipoContacto.WHATSAPP)

    // Números tomados de los sitios oficiales de cada empresa (noviembre de 2026)
    val EDENOR = Prestador(
        "EDENOR", "Distribuidora de electricidad",
        listOf(
            tel("Emergencias y falta de luz (24 h)", "0800-666-1000"),
            wa("WhatsApp: falta de luz y servicio técnico (24 h)", "11 3900-0000")
        )
    )
    val EDESUR = Prestador(
        "EDESUR", "Distribuidora de electricidad",
        listOf(
            tel("Emergencias y falta de luz (24 h)", "0800-333-3787"),
            wa("WhatsApp: falta de luz y trámites", "11 6187-6995"),
            tel("Atención comercial (lun. a vie. 8 a 17 h)", "0810-222-0200")
        )
    )
    val METROGAS = Prestador(
        "MetroGAS", "Distribuidora de gas natural",
        listOf(
            tel("Emergencias (24 h, todo el año)", "0800-999-1050"),
            wa("WhatsApp: autogestión 24 h", "11 3180-2222"),
            tel("Consultas comerciales (lun. a vie. 8:30 a 17:30 h)", "0800-333-6427")
        )
    )
    val NATURGY = Prestador(
        "Naturgy BAN", "Distribuidora de gas natural",
        listOf(
            tel("Urgencias", "0800-888-1137"),
            wa("WhatsApp", "11 3306-0800"),
            tel("FonoGas: consultas comerciales", "0810-333-46226")
        )
    )
    val AYSA = Prestador(
        "AySA", "Agua y cloacas",
        listOf(
            tel("Atención y reclamos (24 h)", "0800-321-2482"),
            wa("WhatsApp: trámites y reclamos", "11 5984-5794")
        )
    )
    val ENREGE_LUZ = Prestador(
        "ENReGE (ente regulador)", "Si la distribuidora no resuelve tu reclamo",
        listOf(tel("Electricidad", "0800-345-6000"))
    )
    val ENREGE_GAS = Prestador(
        "ENReGE (ente regulador)", "Si la distribuidora no resuelve tu reclamo",
        listOf(tel("Gas", "0800-333-4444"))
    )
    val ERAS = Prestador(
        "ERAS (ente regulador del agua)", "Si AySA no resuelve tu reclamo",
        listOf(tel("Reclamos", "0800-333-0200"))
    )
}

class Zonas(json: String) {

    private class Poligono(val nombre: String, val lat: DoubleArray, val lon: DoubleArray) {
        fun contiene(la: Double, lo: Double): Boolean {
            var dentro = false
            var j = lat.size - 1
            for (i in lat.indices) {
                if ((lat[i] > la) != (lat[j] > la) &&
                    lo < (lon[j] - lon[i]) * (la - lat[i]) / (lat[j] - lat[i]) + lon[i]
                ) dentro = !dentro
                j = i
            }
            return dentro
        }

        /** Distancia aproximada en km al borde (para puntos apenas afuera del polígono). */
        fun distanciaKm(la: Double, lo: Double): Double {
            val kx = 111.32 * cos(Math.toRadians(la))
            val ky = 110.57
            var mejor = Double.MAX_VALUE
            for (i in lat.indices) {
                val j = (i + 1) % lat.size
                val ax = (lon[i] - lo) * kx; val ay = (lat[i] - la) * ky
                val bx = (lon[j] - lo) * kx; val by = (lat[j] - la) * ky
                val dx = bx - ax; val dy = by - ay
                val l2 = dx * dx + dy * dy
                val t = if (l2 == 0.0) 0.0 else ((-ax * dx - ay * dy) / l2).coerceIn(0.0, 1.0)
                val px = ax + t * dx; val py = ay + t * dy
                mejor = min(mejor, Math.sqrt(px * px + py * py))
            }
            return mejor
        }
    }

    private val distribuidoras: List<Poligono>
    private val partidos: List<Poligono>

    init {
        val o = JSONObject(json)
        val d = o.getJSONObject("distribuidoras")
        distribuidoras = d.keys().asSequence().map { poligono(it, d.getJSONArray(it)) }.toList()
        val p = o.getJSONArray("partidos")
        partidos = (0 until p.length()).map {
            val x = p.getJSONObject(it)
            poligono(x.getString("nombre"), x.getJSONArray("poligono"))
        }
    }

    private fun poligono(nombre: String, a: JSONArray): Poligono {
        val la = DoubleArray(a.length()); val lo = DoubleArray(a.length())
        for (i in 0 until a.length()) {
            val p = a.getJSONArray(i)
            la[i] = p.getDouble(0); lo[i] = p.getDouble(1)
        }
        return Poligono(nombre, la, lo)
    }

    /** Busca el polígono que contiene el punto; si ninguno, el más cercano a menos de 1 km (bordes, costa). */
    private fun buscar(lista: List<Poligono>, la: Double, lo: Double): String? =
        lista.firstOrNull { it.contiene(la, lo) }?.nombre
            ?: lista.map { it to it.distanciaKm(la, lo) }.filter { it.second < 1.0 }.minByOrNull { it.second }?.first?.nombre

    fun distribuidoraElectrica(la: Double, lo: Double): Empresa? =
        when (buscar(distribuidoras, la, lo)) {
            "EDENOR" -> Empresa.EDENOR
            "EDESUR" -> Empresa.EDESUR
            else -> null
        }

    fun partido(la: Double, lo: Double): String? = buscar(partidos, la, lo)

    fun zona(la: Double, lo: Double): Zona {
        val partido = partido(la, lo)
        val luz = when (distribuidoraElectrica(la, lo)) {
            Empresa.EDENOR -> Contactos.EDENOR
            Empresa.EDESUR -> Contactos.EDESUR
            null -> null
        }
        val gas = when (partido) {
            in PARTIDOS_METROGAS -> Contactos.METROGAS
            in PARTIDOS_NATURGY -> Contactos.NATURGY
            else -> null
        }
        val aysa = when (partido) {
            null -> null
            in PARTIDOS_AYSA -> true
            else -> false
        }
        return Zona(partido, luz, gas, aysa)
    }

    companion object {
        /** CABA y 11 partidos del sur (MetroGAS). */
        val PARTIDOS_METROGAS = setOf(
            "CABA", "ALMIRANTE BROWN", "AVELLANEDA", "BERAZATEGUI", "ESTEBAN ECHEVERRIA", "EZEIZA",
            "FLORENCIO VARELA", "LANUS", "LOMAS DE ZAMORA", "QUILMES", "PRESIDENTE PERON", "SAN VICENTE"
        )
        /** Partidos del norte y oeste del AMBA atendidos por Naturgy BAN. Cañuelas no está confirmado. */
        val PARTIDOS_NATURGY = setOf(
            "ESCOBAR", "GRAL LAS HERAS", "GRAL RODRIGUEZ", "SAN MARTIN", "TRES DE FEBRERO", "MORON",
            "LA MATANZA", "MALVINAS ARGENTINAS", "JOSE C PAZ", "MARCOS PAZ", "MERLO", "MORENO", "PILAR",
            "TIGRE", "SAN MIGUEL", "ITUZAINGO", "HURLINGHAM", "SAN ISIDRO", "VICENTE LOPEZ", "SAN FERNANDO"
        )
        /** CABA, los 17 partidos originales de la concesión y los 9 incorporados desde 2015. */
        val PARTIDOS_AYSA = setOf(
            "CABA", "ALMIRANTE BROWN", "AVELLANEDA", "ESTEBAN ECHEVERRIA", "EZEIZA", "HURLINGHAM",
            "ITUZAINGO", "LA MATANZA", "LANUS", "LOMAS DE ZAMORA", "MORON", "QUILMES", "SAN FERNANDO",
            "SAN ISIDRO", "SAN MARTIN", "TIGRE", "TRES DE FEBRERO", "VICENTE LOPEZ",
            "ESCOBAR", "PILAR", "SAN MIGUEL", "JOSE C PAZ", "MALVINAS ARGENTINAS", "MORENO", "MERLO",
            "FLORENCIO VARELA", "PRESIDENTE PERON"
        )

        /** "LOMAS DE ZAMORA" -> "Lomas de Zamora"; "CABA" queda igual. */
        fun nombreLindo(p: String): String {
            if (p == "CABA") return "CABA"
            val chicas = setOf("de", "del", "la", "las", "los", "y")
            return p.lowercase().split(" ").mapIndexed { i, w ->
                when {
                    w == "gral" -> "Gral."
                    i > 0 && w in chicas -> w
                    w.length == 1 -> w.uppercase() + "."
                    else -> w.replaceFirstChar { it.uppercase() }
                }
            }.joinToString(" ")
                .replace("Lanus", "Lanús").replace("Moron", "Morón").replace("Ituzaingo", "Ituzaingó")
                .replace("Echeverria", "Echeverría").replace("Martin", "Martín").replace("Peron", "Perón")
                .replace("Jose", "José").replace("Rodriguez", "Rodríguez").replace("Lopez", "López")
        }
    }
}
