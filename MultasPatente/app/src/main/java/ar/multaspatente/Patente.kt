package ar.multaspatente

/** Formatos de patente argentinos y lectura de una patente desde texto de OCR. */
object Patente {
    // L = letra, D = dígito. El orden es la prioridad al buscar en una foto.
    private val FORMATOS = listOf("LLDDDLL", "LLLDDD", "LDDDLLL", "DDDLLL")

    private val A_LETRA = mapOf('0' to 'O', '1' to 'I', '5' to 'S', '8' to 'B', '2' to 'Z', '6' to 'G', '4' to 'A')
    private val A_DIGITO = mapOf('O' to '0', 'Q' to '0', 'D' to '0', 'I' to '1', 'L' to '1', 'S' to '5', 'B' to '8', 'Z' to '2', 'G' to '6', 'T' to '7')

    fun normalizar(s: String): String = s.uppercase().filter { it in 'A'..'Z' || it in '0'..'9' }

    private fun encaja(s: String, f: String) = s.length == f.length &&
        s.indices.all { if (f[it] == 'L') s[it] in 'A'..'Z' else s[it] in '0'..'9' }

    fun valida(s: String): Boolean = FORMATOS.any { encaja(s, it) }

    /** "AB123CD" -> "AB 123 CD", "ABC123" -> "ABC 123". */
    fun formatear(p: String): String = when {
        encaja(p, "LLDDDLL") -> "${p.substring(0, 2)} ${p.substring(2, 5)} ${p.substring(5)}"
        encaja(p, "LLLDDD") || encaja(p, "DDDLLL") -> "${p.substring(0, 3)} ${p.substring(3)}"
        encaja(p, "LDDDLLL") -> "${p.substring(0, 4)} ${p.substring(4)}"
        else -> p
    }

    /** Intenta llevar [s] al formato [f] corrigiendo confusiones típicas del OCR (O/0, I/1, S/5...). */
    private fun corregir(s: String, f: String): String? {
        val sb = StringBuilder()
        for (i in f.indices) {
            val c = s[i]
            val ok = if (f[i] == 'L') (if (c in 'A'..'Z') c else A_LETRA[c]) else (if (c in '0'..'9') c else A_DIGITO[c])
            sb.append(ok ?: return null)
        }
        return sb.toString()
    }

    /** Busca la patente más probable en el texto leído de una foto. */
    fun buscar(textoOcr: String): String? {
        val lineas = textoOcr.lines().map(::normalizar).filter { it.length >= 6 }
        val fuentes = lineas + normalizar(textoOcr.replace('\n', ' '))
        // 1) coincidencia exacta  2) con correcciones de OCR
        for (corrige in listOf(false, true)) {
            for (fuente in fuentes) {
                // Una línea que es exactamente la patente tiene prioridad.
                for (f in FORMATOS) {
                    if (fuente.length == f.length) {
                        val r = if (corrige) corregir(fuente, f) else fuente.takeIf { encaja(it, f) }
                        if (r != null) return r
                    }
                }
            }
            for (fuente in fuentes) {
                for (f in FORMATOS) {
                    for (i in 0..fuente.length - f.length) {
                        val v = fuente.substring(i, i + f.length)
                        // Evita cortar en medio de un bloque más largo de letras/dígitos del mismo tipo.
                        if (!bordeLimpio(fuente, i, f)) continue
                        val r = if (corrige) corregir(v, f) else v.takeIf { encaja(it, f) }
                        if (r != null) return r
                    }
                }
            }
        }
        return null
    }

    private fun bordeLimpio(s: String, i: Int, f: String): Boolean {
        val antes = s.getOrNull(i - 1)
        val despues = s.getOrNull(i + f.length)
        val tipoIni = f.first(); val tipoFin = f.last()
        fun mismo(c: Char?, t: Char) = c != null && (if (t == 'L') c in 'A'..'Z' else c in '0'..'9')
        return !mismo(antes, tipoIni) && !mismo(despues, tipoFin)
    }
}
