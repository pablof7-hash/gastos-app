package ar.editoria

import android.content.Context
import org.json.JSONArray

/** Ajustes persistentes (almacenamiento privado de la app). */
class Prefs(ctx: Context) {
    private val sp = ctx.applicationContext.getSharedPreferences("editoria", Context.MODE_PRIVATE)

    var apiKey: String
        get() = sp.getString("key", "") ?: ""
        set(v) = sp.edit().putString("key", v.trim()).apply()
    var modelo: String
        get() = sp.getString("modelo", MODELOS[0]) ?: MODELOS[0]
        set(v) = sp.edit().putString("modelo", v.trim().ifEmpty { MODELOS[0] }).apply()
    var calidad: String
        get() = sp.getString("calidad", "medium") ?: "medium"
        set(v) = sp.edit().putString("calidad", v).apply()
    var paralelo: Int
        get() = sp.getInt("paralelo", 2)
        set(v) = sp.edit().putInt("paralelo", v.coerceIn(1, 3)).apply()
    var carpeta: String
        get() = sp.getString("carpeta", "") ?: ""
        set(v) = sp.edit().putString("carpeta", v).apply()
    var prompt: String
        get() = sp.getString("prompt", "") ?: ""
        set(v) = sp.edit().putString("prompt", v).apply()

    fun recientes(): List<String> {
        val a = JSONArray(sp.getString("recientes", "[]") ?: "[]")
        return List(a.length()) { a.getString(it) }
    }

    fun agregarReciente(p: String) {
        val t = p.trim()
        if (t.isEmpty()) return
        val l = (listOf(t) + recientes().filter { it != t }).take(6)
        sp.edit().putString("recientes", JSONArray(l).toString()).apply()
    }

    companion object {
        val MODELOS = listOf("gpt-image-1", "gpt-image-1.5", "gpt-image-1-mini")
        val CALIDADES = listOf("low" to "Baja", "medium" to "Media", "high" to "Alta")
    }
}
