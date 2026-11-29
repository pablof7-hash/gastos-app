package ar.ticketocr

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

data class SavedTicket(
    val id: Long,
    val comercio: String,
    val cuit: String,
    val fecha: String,
    val total: String,
    val textoOcr: String = "",
)

/** Historial simple guardado en SharedPreferences como JSON. */
class TicketStore(context: Context) {
    private val prefs = context.getSharedPreferences("tickets", Context.MODE_PRIVATE)

    fun all(): List<SavedTicket> {
        val arr = JSONArray(prefs.getString("items", "[]"))
        return (0 until arr.length()).map { i ->
            val o = arr.getJSONObject(i)
            SavedTicket(
                o.getLong("id"), o.optString("comercio"), o.optString("cuit"),
                o.optString("fecha"), o.optString("total"), o.optString("textoOcr"),
            )
        }
    }

    fun add(t: SavedTicket) = save(listOf(t) + all())

    fun remove(id: Long) = save(all().filterNot { it.id == id })

    private fun save(list: List<SavedTicket>) {
        val arr = JSONArray()
        list.forEach {
            arr.put(
                JSONObject().put("id", it.id).put("comercio", it.comercio).put("cuit", it.cuit)
                    .put("fecha", it.fecha).put("total", it.total)
                    .put("textoOcr", it.textoOcr)
            )
        }
        prefs.edit().putString("items", arr.toString()).apply()
    }
}
