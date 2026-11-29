package ar.ticketocr

import android.os.Bundle
import android.view.Gravity
import android.view.inputmethod.EditorInfo
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import ar.ticketocr.databinding.ActivitySettingsBinding
import com.google.android.material.button.MaterialButton
import com.google.android.material.dialog.MaterialAlertDialogBuilder

/** Configuración: alta y baja de formas de pago. */
class SettingsActivity : AppCompatActivity() {

    private lateinit var b: ActivitySettingsBinding
    private lateinit var db: GastosDb

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        b = ActivitySettingsBinding.inflate(layoutInflater)
        setContentView(b.root)
        b.toolbar.setNavigationIcon(androidx.appcompat.R.drawable.abc_ic_ab_back_material)
        b.toolbar.setNavigationOnClickListener { finish() }
        db = GastosDb.get(this)

        b.btnAgregar.setOnClickListener { agregar() }
        b.edNueva.setOnEditorActionListener { _, action, _ ->
            if (action == EditorInfo.IME_ACTION_DONE) { agregar(); true } else false
        }
        render()
    }

    private fun agregar() {
        val nombre = b.edNueva.text.toString().trim().replace(Regex("\\s+"), " ")
        if (nombre.isEmpty()) return
        if (db.agregarFormaPago(nombre)) {
            b.edNueva.setText("")
            render()
        } else {
            Toast.makeText(this, "\"$nombre\" ya existe", Toast.LENGTH_SHORT).show()
        }
    }

    private fun render() {
        val formas = db.formasPago()
        b.lista.removeAllViews()
        for (f in formas) {
            val fila = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }
            fila.addView(TextView(this).apply {
                text = f
                textSize = 16f
            }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
            fila.addView(
                MaterialButton(this, null, com.google.android.material.R.attr.borderlessButtonStyle).apply {
                    text = "Borrar"
                    isEnabled = formas.size > 1
                    setOnClickListener { confirmarBorrado(f) }
                }
            )
            b.lista.addView(fila)
        }
    }

    private fun confirmarBorrado(nombre: String) {
        MaterialAlertDialogBuilder(this)
            .setMessage("¿Borrar la forma de pago \"$nombre\"?\nLos gastos ya guardados la conservan.")
            .setPositiveButton("Borrar") { _, _ -> db.borrarFormaPago(nombre); render() }
            .setNegativeButton("Cancelar", null)
            .show()
    }
}
