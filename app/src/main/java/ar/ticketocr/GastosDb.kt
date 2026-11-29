package ar.ticketocr

import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import org.json.JSONArray
import java.time.LocalDate

/** Base SQLite local con los gastos y las formas de pago configurables. */
class GastosDb private constructor(private val context: Context) :
    SQLiteOpenHelper(context, "gastos.db", null, 2) {

    companion object {
        @Volatile private var instance: GastosDb? = null
        fun get(context: Context): GastosDb = instance ?: synchronized(this) {
            instance ?: GastosDb(context.applicationContext).also {
                instance = it
                it.migrarDesdePrefs()
            }
        }
    }

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            """CREATE TABLE gastos (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                fecha TEXT NOT NULL,            -- yyyy-MM-dd
                comercio TEXT NOT NULL DEFAULT '',
                cuit TEXT NOT NULL DEFAULT '',
                total REAL NOT NULL,
                moneda TEXT NOT NULL DEFAULT 'ARS',
                forma_pago TEXT NOT NULL DEFAULT '',
                texto_ocr TEXT NOT NULL DEFAULT '',
                creado INTEGER NOT NULL,
                informado INTEGER NOT NULL DEFAULT 0,
                informado_en INTEGER
            )"""
        )
        db.execSQL("CREATE INDEX idx_gastos_fecha ON gastos(fecha)")
        db.execSQL("CREATE INDEX idx_gastos_informado ON gastos(informado)")
        db.execSQL(
            """CREATE TABLE formas_pago (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                nombre TEXT NOT NULL UNIQUE COLLATE NOCASE
            )"""
        )
        FORMAS_PAGO_DEFAULT.forEach { db.insert("formas_pago", null, ContentValues().apply { put("nombre", it) }) }
        crearMonedas(db)
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        if (oldVersion < 2) crearMonedas(db)
    }

    private fun crearMonedas(db: SQLiteDatabase) {
        db.execSQL(
            """CREATE TABLE monedas (
                codigo TEXT PRIMARY KEY COLLATE NOCASE,
                simbolo TEXT NOT NULL,
                nombre TEXT NOT NULL DEFAULT '',
                orden INTEGER NOT NULL
            )"""
        )
        Monedas.DEFAULT.forEachIndexed { i, m -> insertarMoneda(db, m, i) }
    }

    private fun insertarMoneda(db: SQLiteDatabase, m: Moneda, orden: Int): Boolean =
        db.insertWithOnConflict(
            "monedas", null,
            ContentValues().apply {
                put("codigo", m.codigo); put("simbolo", m.simbolo); put("nombre", m.nombre); put("orden", orden)
            },
            SQLiteDatabase.CONFLICT_IGNORE,
        ) != -1L

    // ---------- Monedas ----------

    fun monedas(): List<Moneda> =
        readableDatabase.rawQuery("SELECT codigo, simbolo, nombre FROM monedas ORDER BY orden, codigo", null)
            .use { c -> buildList { while (c.moveToNext()) add(Moneda(c.getString(0), c.getString(1), c.getString(2))) } }

    fun simbolos(): Map<String, String> = monedas().associate { it.codigo to it.simbolo }

    /** Devuelve false si el código ya existía. */
    fun agregarMoneda(m: Moneda): Boolean {
        val orden = readableDatabase.rawQuery("SELECT COALESCE(MAX(orden), 0) + 1 FROM monedas", null)
            .use { if (it.moveToFirst()) it.getInt(0) else 99 }
        return insertarMoneda(writableDatabase, m, orden)
    }

    fun borrarMoneda(codigo: String) {
        if (codigo.equals(Monedas.ARS, ignoreCase = true)) return
        writableDatabase.delete("monedas", "codigo = ?", arrayOf(codigo))
    }

    fun usosMoneda(codigo: String): Int =
        readableDatabase.rawQuery("SELECT COUNT(*) FROM gastos WHERE moneda = ?", arrayOf(codigo))
            .use { if (it.moveToFirst()) it.getInt(0) else 0 }

    // ---------- Gastos ----------

    fun insertar(g: Gasto): Long = writableDatabase.insert("gastos", null, valores(g))

    fun actualizar(g: Gasto) {
        writableDatabase.update("gastos", valores(g), "id = ?", arrayOf(g.id.toString()))
    }

    fun borrar(id: Long) {
        writableDatabase.delete("gastos", "id = ?", arrayOf(id.toString()))
    }

    fun buscar(id: Long): Gasto? = consultar("id = ?", arrayOf(id.toString())).firstOrNull()

    fun todos(limite: Int? = null): List<Gasto> = consultar(null, null, limite)

    fun pendientes(limite: Int? = null): List<Gasto> = consultar("informado = 0", null, limite)

    fun contar(soloPendientes: Boolean): Int {
        val where = if (soloPendientes) " WHERE informado = 0" else ""
        readableDatabase.rawQuery("SELECT COUNT(*) FROM gastos$where", null).use {
            return if (it.moveToFirst()) it.getInt(0) else 0
        }
    }

    /** Gastos no informados con fecha dentro de [desde, hasta] (null = sin límite). */
    fun pendientesEntre(desde: LocalDate?, hasta: LocalDate?): List<Gasto> {
        val (w, a) = rango(desde, hasta)
        return consultar((listOf("informado = 0") + w).joinToString(" AND "), a.toTypedArray())
            .sortedWith(compareBy({ it.fecha }, { it.id }))
    }

    /** Todos los gastos (informados o no) con fecha dentro de [desde, hasta]. */
    fun entre(desde: LocalDate, hasta: LocalDate): List<Gasto> {
        val (w, a) = rango(desde, hasta)
        return consultar(w.joinToString(" AND "), a.toTypedArray())
    }

    fun marcarInformados(ids: Collection<Long>, informado: Boolean) {
        if (ids.isEmpty()) return
        val db = writableDatabase
        db.beginTransaction()
        try {
            val cv = ContentValues().apply {
                put("informado", if (informado) 1 else 0)
                if (informado) put("informado_en", System.currentTimeMillis()) else putNull("informado_en")
            }
            ids.forEach { db.update("gastos", cv, "id = ?", arrayOf(it.toString())) }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    private fun rango(desde: LocalDate?, hasta: LocalDate?): Pair<List<String>, List<String>> {
        val w = mutableListOf<String>()
        val a = mutableListOf<String>()
        desde?.let { w += "fecha >= ?"; a += it.toString() }
        hasta?.let { w += "fecha <= ?"; a += it.toString() }
        return w to a
    }

    private fun consultar(where: String?, args: Array<String>?, limite: Int? = null): List<Gasto> =
        readableDatabase.query(
            "gastos", null, where?.ifEmpty { null }, args, null, null,
            "fecha DESC, id DESC", limite?.toString()
        ).use { c -> buildList { while (c.moveToNext()) add(leer(c)) } }

    private fun leer(c: Cursor): Gasto {
        fun s(col: String) = c.getString(c.getColumnIndexOrThrow(col)) ?: ""
        val idxInfEn = c.getColumnIndexOrThrow("informado_en")
        return Gasto(
            id = c.getLong(c.getColumnIndexOrThrow("id")),
            fecha = LocalDate.parse(s("fecha")),
            comercio = s("comercio"),
            cuit = s("cuit"),
            total = c.getDouble(c.getColumnIndexOrThrow("total")),
            moneda = s("moneda"),
            formaPago = s("forma_pago"),
            textoOcr = s("texto_ocr"),
            creado = c.getLong(c.getColumnIndexOrThrow("creado")),
            informado = c.getInt(c.getColumnIndexOrThrow("informado")) != 0,
            informadoEn = if (c.isNull(idxInfEn)) null else c.getLong(idxInfEn),
        )
    }

    private fun valores(g: Gasto) = ContentValues().apply {
        put("fecha", g.fecha.toString())
        put("comercio", g.comercio)
        put("cuit", g.cuit)
        put("total", g.total)
        put("moneda", g.moneda)
        put("forma_pago", g.formaPago)
        put("texto_ocr", g.textoOcr)
        put("creado", g.creado)
        put("informado", if (g.informado) 1 else 0)
        if (g.informadoEn != null) put("informado_en", g.informadoEn) else putNull("informado_en")
    }

    // ---------- Formas de pago ----------

    fun formasPago(): List<String> =
        readableDatabase.rawQuery("SELECT nombre FROM formas_pago ORDER BY id", null)
            .use { c -> buildList { while (c.moveToNext()) add(c.getString(0)) } }

    /** Devuelve false si ya existía (sin distinguir mayúsculas). */
    fun agregarFormaPago(nombre: String): Boolean =
        writableDatabase.insertWithOnConflict(
            "formas_pago", null, ContentValues().apply { put("nombre", nombre.trim()) },
            SQLiteDatabase.CONFLICT_IGNORE
        ) != -1L

    fun borrarFormaPago(nombre: String) {
        writableDatabase.delete("formas_pago", "nombre = ?", arrayOf(nombre))
    }

    // ---------- Migración desde la v0.2 (SharedPreferences) ----------

    private fun migrarDesdePrefs() {
        val prefs = context.getSharedPreferences("tickets", Context.MODE_PRIVATE)
        val json = prefs.getString("items", null) ?: return
        val arr = runCatching { JSONArray(json) }.getOrNull()
        if (arr != null) {
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                val total = TicketParser.parseAmount(o.optString("total")) ?: continue
                insertar(
                    Gasto(
                        fecha = Fmt.parseFecha(o.optString("fecha")) ?: LocalDate.now(),
                        comercio = o.optString("comercio"),
                        cuit = o.optString("cuit"),
                        total = total,
                        moneda = Monedas.ARS,
                        formaPago = "",
                        textoOcr = o.optString("textoOcr"),
                        creado = o.optLong("id", System.currentTimeMillis()),
                    )
                )
            }
        }
        prefs.edit().remove("items").apply()
    }
}
