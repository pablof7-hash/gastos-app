package ar.multaspatente

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.text.Editable
import android.text.InputFilter
import android.text.InputType
import android.text.TextWatcher
import android.view.Gravity
import android.view.inputmethod.EditorInfo
import android.widget.EditText
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.FileProvider
import com.google.mlkit.common.MlKitException
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import java.io.File

class MainActivity : AppCompatActivity() {

    private lateinit var entrada: EditText
    private lateinit var ayuda: TextView
    private lateinit var recientesFila: LinearLayout
    private lateinit var recientesTitulo: TextView
    private val elegidos = linkedSetOf(Sitio.CABA, Sitio.PBA)
    private var fotoUri: Uri? = null
    private var leyendo = false

    private val prefs by lazy { getSharedPreferences("datos", MODE_PRIVATE) }

    private val sacarFoto = registerForActivityResult(ActivityResultContracts.TakePicture()) { ok ->
        val uri = fotoUri
        if (ok && uri != null) leerPatente(uri) else Toast.makeText(this, "No se sacó la foto", Toast.LENGTH_SHORT).show()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val raiz = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(28), dp(20), dp(24))
        }
        raiz.agregar(texto("Consultá infracciones de tránsito", 13f, MU))
        raiz.agregar(texto("Multas por patente", 28f, TX, true), t = 2)

        // Campo de la patente con aspecto de chapa Mercosur.
        val chapa = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = fondo(android.graphics.Color.WHITE, 10, android.graphics.Color.BLACK)
            clipToOutline = true
            outlineProvider = android.view.ViewOutlineProvider.BACKGROUND
        }
        chapa.addView(texto("REPÚBLICA ARGENTINA", 11f, android.graphics.Color.WHITE, true).apply {
            gravity = Gravity.CENTER; setBackgroundColor(AZUL_PATENTE); setPadding(0, dp(3), 0, dp(3))
        }, LinearLayout.LayoutParams(MATCH, WRAP))
        entrada = EditText(this).apply {
            hint = "AB 123 CD"
            setHintTextColor(android.graphics.Color.parseColor("#B8BCC4"))
            setTextColor(android.graphics.Color.parseColor("#111111"))
            textSize = 34f
            typeface = android.graphics.Typeface.create(android.graphics.Typeface.MONOSPACE, android.graphics.Typeface.BOLD)
            gravity = Gravity.CENTER
            background = null
            letterSpacing = 0.08f
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
            filters = arrayOf(InputFilter.AllCaps(), InputFilter.LengthFilter(9))
            imeOptions = EditorInfo.IME_ACTION_SEARCH
            setOnEditorActionListener { _, a, _ -> if (a == EditorInfo.IME_ACTION_SEARCH) { consultar(); true } else false }
            addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
                override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
                override fun afterTextChanged(s: Editable?) = actualizarAyuda()
            })
        }
        chapa.addView(entrada, LinearLayout.LayoutParams(MATCH, WRAP))
        raiz.agregar(chapa, t = 24)

        ayuda = texto("", 13f, MU)
        raiz.agregar(ayuda, t = 8)

        raiz.agregar(boton("Escanear patente con la cámara", false, R.drawable.ic_camara) { abrirCamara() }, t = 14)

        raiz.agregar(texto("Dónde consultar", 13f, MU, true), t = 24)
        for (s in Sitio.values()) raiz.agregar(opcionSitio(s), t = 8)

        raiz.agregar(boton("Consultar", true) { consultar() }, t = 22)

        recientesTitulo = texto("Recientes", 13f, MU, true)
        raiz.agregar(recientesTitulo, t = 24)
        recientesFila = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        raiz.agregar(HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false
            addView(recientesFila)
        }, t = 8)

        raiz.agregar(texto(
            "La consulta se hace en los sitios oficiales de cada jurisdicción. " +
                "Vos confirmás el captcha «No soy un robot»; la app completa la patente, envía la consulta y te muestra el resultado. " +
                "Las patentes recientes se guardan sólo en este teléfono.", 12f, MU), t = 28)

        setContentView(ScrollView(this).apply { isFillViewport = true; addView(raiz) })
        actualizarAyuda()
    }

    override fun onResume() {
        super.onResume()
        mostrarRecientes()
    }

    private fun opcionSitio(s: Sitio): LinearLayout = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        setPadding(dp(14), dp(12), dp(14), dp(12))
        val marca = texto("", 16f, AC_TX, true).apply { gravity = Gravity.CENTER }
        addView(marca, LinearLayout.LayoutParams(dp(24), dp(24)))
        val col = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
        col.addView(texto(s.nombre, 15f, TX, true))
        col.addView(texto(s.url.substringAfter("://").substringBefore("/"), 12f, MU))
        addView(col, LinearLayout.LayoutParams(0, WRAP, 1f).apply { marginStart = dp(12) })
        isClickable = true
        fun pintar() {
            val on = s in elegidos
            background = ripple(fondo(if (on) SF2 else SF, 12, if (on) AC else BD))
            marca.text = if (on) "✓" else ""
            marca.background = if (on) fondo(AC, 6) else fondo(SF, 6, MU)
            contentDescription = s.nombre + if (on) ", seleccionado" else ", no seleccionado"
        }
        pintar()
        setOnClickListener {
            if (s in elegidos) {
                if (elegidos.size > 1) elegidos.remove(s)
                else Toast.makeText(context, "Elegí al menos una", Toast.LENGTH_SHORT).show()
            } else elegidos.add(s)
            pintar()
        }
    }

    private fun patente() = Patente.normalizar(entrada.text.toString())

    private fun actualizarAyuda() {
        val p = patente()
        ayuda.text = when {
            p.isEmpty() -> "Autos: AB123CD o ABC123 · Motos: A123BCD o 123ABC"
            Patente.valida(p) -> "Patente ${Patente.formatear(p)} ✓"
            else -> "Formato no válido todavía (autos AB123CD / ABC123, motos A123BCD / 123ABC)"
        }
        ayuda.setTextColor(if (p.isNotEmpty() && Patente.valida(p)) VERDE else MU)
    }

    private fun consultar() {
        val p = patente()
        if (!Patente.valida(p)) {
            Toast.makeText(this, "Revisá la patente: ${if (p.isEmpty()) "está vacía" else "formato no válido"}", Toast.LENGTH_SHORT).show()
            return
        }
        guardarReciente(p)
        startActivity(Intent(this, ConsultaActivity::class.java)
            .putExtra(ConsultaActivity.EXTRA_PATENTE, p)
            .putExtra(ConsultaActivity.EXTRA_SITIOS, elegidos.map { it.name }.toTypedArray()))
    }

    // ---- Escaneo ----

    private fun abrirCamara() {
        if (leyendo) return
        val dir = File(cacheDir, "fotos").apply { mkdirs() }
        val f = File(dir, "patente.jpg")
        val uri = FileProvider.getUriForFile(this, "ar.multaspatente.fotos", f)
        fotoUri = uri
        try {
            sacarFoto.launch(uri)
        } catch (e: Exception) {
            Toast.makeText(this, "No hay una app de cámara disponible", Toast.LENGTH_LONG).show()
        }
    }

    private fun leerPatente(uri: Uri) {
        leyendo = true
        ayuda.text = "Leyendo la patente…"
        ayuda.setTextColor(MU)
        val imagen = try { InputImage.fromFilePath(this, uri) } catch (e: Exception) {
            leyendo = false; actualizarAyuda()
            Toast.makeText(this, "No se pudo abrir la foto", Toast.LENGTH_SHORT).show(); return
        }
        val lector = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
        lector.process(imagen)
            .addOnSuccessListener { r ->
                val p = Patente.buscar(r.text)
                if (p != null) {
                    entrada.setText(p)
                    entrada.setSelection(entrada.text.length)
                    Toast.makeText(this, "Patente leída: ${Patente.formatear(p)}. Verificala antes de consultar.", Toast.LENGTH_LONG).show()
                } else {
                    Toast.makeText(this, "No encontré una patente en la foto. Probá más cerca y de frente, o escribila.", Toast.LENGTH_LONG).show()
                }
            }
            .addOnFailureListener { e ->
                val msg = if (e is MlKitException && e.errorCode == MlKitException.UNAVAILABLE)
                    "El lector de texto de Google se está descargando. Probá de nuevo en un minuto."
                else "No se pudo leer la foto"
                Toast.makeText(this, msg, Toast.LENGTH_LONG).show()
            }
            .addOnCompleteListener {
                lector.close()
                leyendo = false
                File(cacheDir, "fotos/patente.jpg").delete()
                actualizarAyuda()
            }
    }

    // ---- Recientes ----

    private fun recientes(): List<String> = prefs.getString("recientes", "")!!.split(',').filter { it.isNotBlank() }

    private fun guardarReciente(p: String) {
        val l = (listOf(p) + recientes().filter { it != p }).take(8)
        prefs.edit().putString("recientes", l.joinToString(",")).apply()
    }

    private fun mostrarRecientes() {
        recientesFila.removeAllViews()
        val l = recientes()
        recientesTitulo.visibility = if (l.isEmpty()) android.view.View.GONE else android.view.View.VISIBLE
        for (p in l) {
            val v = chapa(p, 17f)
            v.isClickable = true
            v.contentDescription = "Patente ${Patente.formatear(p)}. Mantené presionado para borrarla."
            v.setOnClickListener { entrada.setText(p); entrada.setSelection(entrada.text.length) }
            v.setOnLongClickListener {
                prefs.edit().putString("recientes", recientes().filter { it != p }.joinToString(",")).apply()
                mostrarRecientes(); true
            }
            recientesFila.addView(v, LinearLayout.LayoutParams(WRAP, WRAP).apply { marginEnd = dp(10) })
        }
    }
}
