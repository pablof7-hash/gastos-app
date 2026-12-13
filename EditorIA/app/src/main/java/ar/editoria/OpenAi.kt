package ar.editoria

import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.util.UUID

class ApiError(msg: String, val codigo: Int = 0) : Exception(msg)

/** Cliente mínimo de POST /v1/images/edits (multipart). */
object OpenAi {
    private const val URL_EDITS = "https://api.openai.com/v1/images/edits"

    /** Instrucciones fijas que se agregan al prompt del usuario para proteger la identidad y la composición. */
    fun promptFinal(usuario: String): String =
        "Edit this photo following this instruction: ${usuario.trim()}\n\n" +
        "STRICT RULES: Keep the identity of every person exactly as in the original: same face, facial features, " +
        "expression, skin tone, hair, age, body shape and proportions. Do not beautify, retouch or reshape any person. " +
        "Keep the original framing, composition, perspective and every element that the instruction does not mention. " +
        "Do not add text, logos, watermarks or borders. Flat or smeared strips along the image edges are padding: leave them untouched."

    fun editar(clave: String, modelo: String, calidad: String, prompt: String, p: Imagen.Preparada, nombre: String): ByteArray {
        var ultimo: ApiError? = null
        for (intento in 0..2) {
            try {
                return una(clave, modelo, calidad, prompt, p, nombre)
            } catch (e: ApiError) {
                ultimo = e
                val reintentable = e.codigo == 429 || e.codigo >= 500 || e.codigo == 0
                if (!reintentable || intento == 2) throw e
                Thread.sleep(if (e.codigo == 429) 20_000L * (intento + 1) else 5_000L * (intento + 1))
            }
        }
        throw ultimo ?: ApiError("Error desconocido")
    }

    private fun una(clave: String, modelo: String, calidad: String, prompt: String, p: Imagen.Preparada, nombre: String): ByteArray {
        val b = "----editoria" + UUID.randomUUID().toString().replace("-", "")
        val out = ByteArrayOutputStream()
        fun campo(k: String, v: String) {
            out.write("--$b\r\nContent-Disposition: form-data; name=\"$k\"\r\n\r\n$v\r\n".toByteArray())
        }
        campo("model", modelo)
        campo("prompt", promptFinal(prompt))
        campo("size", "${p.tam.first}x${p.tam.second}")
        campo("quality", calidad)
        campo("n", "1")
        if (!modelo.contains("mini")) campo("input_fidelity", "high")
        val safe = nombre.substringBeforeLast('.').replace(Regex("[^A-Za-z0-9_-]"), "_").ifEmpty { "foto" } + ".jpg"
        out.write("--$b\r\nContent-Disposition: form-data; name=\"image[]\"; filename=\"$safe\"\r\nContent-Type: image/jpeg\r\n\r\n".toByteArray())
        out.write(p.jpeg)
        out.write("\r\n--$b--\r\n".toByteArray())
        val cuerpo = out.toByteArray()

        val c = URL(URL_EDITS).openConnection() as HttpURLConnection
        try {
            Trabajo.conexiones.add(c)
            c.requestMethod = "POST"
            c.connectTimeout = 30_000
            c.readTimeout = 360_000
            c.doOutput = true
            c.setRequestProperty("Authorization", "Bearer $clave")
            c.setRequestProperty("Content-Type", "multipart/form-data; boundary=$b")
            c.setFixedLengthStreamingMode(cuerpo.size)
            c.outputStream.use { it.write(cuerpo) }
            val code = c.responseCode
            val txt = (if (code in 200..299) c.inputStream else c.errorStream)?.use { it.readBytes() }?.toString(Charsets.UTF_8) ?: ""
            if (code !in 200..299) throw ApiError(mensaje(code, txt), code)
            val b64 = try {
                JSONObject(txt).getJSONArray("data").getJSONObject(0).getString("b64_json")
            } catch (e: Exception) { throw ApiError("Respuesta inesperada de la API", 502) }
            return android.util.Base64.decode(b64, android.util.Base64.DEFAULT)
        } catch (e: ApiError) {
            throw e
        } catch (e: java.io.IOException) {
            if (Trabajo.cancelado) throw ApiError("Cancelada", -1)
            throw ApiError("Error de red: ${e.message ?: e.javaClass.simpleName}", 0)
        } finally {
            Trabajo.conexiones.remove(c)
            c.disconnect()
        }
    }

    private fun mensaje(code: Int, txt: String): String {
        val m = try { JSONObject(txt).getJSONObject("error").optString("message") } catch (e: Exception) { "" }
        return when {
            code == 401 -> "API key inválida o sin permisos (401)"
            code == 403 -> "Sin acceso al modelo: tu organización debe estar verificada en OpenAI (403). $m".trim()
            code == 429 -> "Límite de uso o saldo agotado (429). $m".trim()
            m.isNotEmpty() -> "$m ($code)"
            else -> "Error HTTP $code"
        }
    }
}
