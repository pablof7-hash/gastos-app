package ar.ticketocr

import android.os.Bundle
import android.text.InputType
import android.view.View
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import ar.ticketocr.databinding.ActivityListaConfigBinding
import ar.ticketocr.databinding.DialogTextoBinding
import ar.ticketocr.databinding.ItemAjusteBinding
import com.google.android.material.dialog.MaterialAlertDialogBuilder

/** Base de las pantallas de configuración: lista con borrar y botón "Agregar". */
abstract class ListaConfigActivity : AppCompatActivity() {

    protected lateinit var b: ActivityListaConfigBinding
    protected val db by lazy { GastosDb.get(this) }

    abstract val titulo: String
    abstract val ayuda: String
    abstract fun render()
    abstract fun agregar()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        b = ActivityListaConfigBinding.inflate(layoutInflater)
        setContentView(b.root)
        b.toolbar.title = titulo
        b.toolbar.setNavigationOnClickListener { finish() }
        b.ayuda.text = ayuda
        b.fabAgregar.setOnClickListener { agregar() }
        render()
    }

    protected fun fila(icono: Int, titulo: String, subtitulo: String, borrable: Boolean, onBorrar: () -> Unit) {
        val f = ItemAjusteBinding.inflate(layoutInflater, b.lista, false)
        f.icono.setImageResource(icono)
        f.titulo.text = titulo
        f.subtitulo.text = subtitulo
        f.subtitulo.visibility = if (subtitulo.isEmpty()) View.GONE else View.VISIBLE
        f.root.background = null
        if (borrable) {
            f.accion.setImageResource(R.drawable.ic_delete)
            f.accion.contentDescription = "Borrar $titulo"
            f.accion.importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_YES
            // Área táctil de 48dp
            val px48 = (48 * resources.displayMetrics.density).toInt()
            val px12 = (12 * resources.displayMetrics.density).toInt()
            f.accion.layoutParams = f.accion.layoutParams.apply { width = px48; height = px48 }
            f.accion.setPadding(px12, px12, px12, px12)
            val tv = android.util.TypedValue()
            theme.resolveAttribute(android.R.attr.selectableItemBackgroundBorderless, tv, true)
            f.accion.setBackgroundResource(tv.resourceId)
            f.accion.setOnClickListener { onBorrar() }
        } else {
            f.accion.visibility = View.INVISIBLE
        }
        b.lista.addView(f.root)
    }

    /** Diálogo con hasta 3 campos; onOk devuelve un mensaje de error o null si se guardó. */
    protected fun dialogo(
        titulo: String,
        campos: List<Pair<String, Int>>,
        onOk: (List<String>) -> String?,
    ) {
        val v = DialogTextoBinding.inflate(layoutInflater)
        val tils = listOf(v.til1, v.til2, v.til3)
        val eds = listOf(v.ed1, v.ed2, v.ed3)
        campos.forEachIndexed { i, (hint, tipo) ->
            tils[i].visibility = View.VISIBLE
            tils[i].hint = hint
            eds[i].inputType = tipo
        }
        val d = MaterialAlertDialogBuilder(this)
            .setTitle(titulo)
            .setView(v.root)
            .setPositiveButton("Agregar", null)
            .setNegativeButton("Cancelar", null)
            .create()
        d.setOnShowListener {
            v.ed1.requestFocus()
            d.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                val valores = eds.take(campos.size).map { it.text.toString().trim().replace(Regex("\\s+"), " ") }
                val error = onOk(valores)
                if (error == null) { d.dismiss(); render() } else tils[0].error = error
            }
        }
        d.window?.setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE)
        d.show()
    }

    protected fun confirmar(mensaje: String, accion: () -> Unit) {
        MaterialAlertDialogBuilder(this)
            .setMessage(mensaje)
            .setPositiveButton("Borrar") { _, _ -> accion(); render() }
            .setNegativeButton("Cancelar", null)
            .show()
    }

    protected fun toast(s: String) = Toast.makeText(this, s, Toast.LENGTH_SHORT).show()
}

class FormasPagoActivity : ListaConfigActivity() {
    override val titulo = "Formas de pago"
    override val ayuda = "Aparecen como opciones al cargar un gasto. Borrar una no modifica los gastos ya guardados."

    override fun render() {
        b.lista.removeAllViews()
        val formas = db.formasPago()
        formas.forEach { f ->
            fila(R.drawable.ic_credit_card, f, "", borrable = formas.size > 1) {
                confirmar("¿Borrar la forma de pago \"$f\"?") { db.borrarFormaPago(f) }
            }
        }
    }

    override fun agregar() = dialogo(
        "Nueva forma de pago",
        listOf("Nombre (ej. Transferencia)" to (InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES)),
    ) { (nombre) ->
        when {
            nombre.isEmpty() -> "Escribí un nombre"
            !db.agregarFormaPago(nombre) -> "\"$nombre\" ya existe"
            else -> null
        }
    }
}

class MonedasActivity : ListaConfigActivity() {
    override val titulo = "Monedas"
    override val ayuda = "ARS es la moneda por defecto de cada gasto nuevo. Los totales de cada moneda se muestran por separado."

    override fun render() {
        b.lista.removeAllViews()
        db.monedas().forEach { m ->
            val esArs = m.codigo.equals(Monedas.ARS, ignoreCase = true)
            val sub = listOfNotNull(
                m.nombre.takeIf { it.isNotEmpty() },
                "símbolo ${m.simbolo}",
                "por defecto".takeIf { esArs },
            ).joinToString(" · ")
            fila(R.drawable.ic_money, m.codigo, sub, borrable = !esArs) {
                val usos = db.usosMoneda(m.codigo)
                val extra = if (usos > 0) "\n$usos gasto(s) la usan y la conservan." else ""
                confirmar("¿Borrar la moneda ${m.codigo}?$extra") { db.borrarMoneda(m.codigo) }
            }
        }
    }

    override fun agregar() = dialogo(
        "Nueva moneda",
        listOf(
            "Código (ej. EUR)" to (InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS),
            "Símbolo (ej. €)" to InputType.TYPE_CLASS_TEXT,
            "Nombre (ej. Euro)" to (InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES),
        ),
    ) { (codigoRaw, simbolo, nombre) ->
        val codigo = codigoRaw.uppercase()
        when {
            !Regex("^[A-Z]{3}$").matches(codigo) -> "El código son 3 letras (ISO 4217)"
            !db.agregarMoneda(Moneda(codigo, simbolo.ifEmpty { codigo }, nombre)) -> "$codigo ya existe"
            else -> null
        }
    }
}
