package ar.ticketocr

import android.content.res.ColorStateList
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.os.Bundle
import android.util.Log
import android.view.View
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.widget.doAfterTextChanged
import androidx.exifinterface.media.ExifInterface
import ar.ticketocr.databinding.ActivityGastoBinding
import com.google.android.material.datepicker.MaterialDatePicker
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import java.io.File
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.concurrent.Executors

/** Alta (desde una foto o a mano) y edición de un gasto. */
class GastoActivity : AppCompatActivity() {

    companion object {
        const val EXTRA_FOTO = "foto"
        const val EXTRA_ID = "id"
    }

    private lateinit var b: ActivityGastoBinding
    private lateinit var db: GastosDb
    private val recognizer by lazy { TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS) }
    private val worker = Executors.newSingleThreadExecutor()

    private var previo: Gasto? = null
    private var foto: File? = null
    private var simbolos: Map<String, String> = emptyMap()
    private var formaElegida: String? = null
    private var hayCambios = false
    private var ocrPendiente = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        b = ActivityGastoBinding.inflate(layoutInflater)
        setContentView(b.root)
        db = GastosDb.get(this)
        simbolos = db.simbolos()

        previo = intent.getLongExtra(EXTRA_ID, -1L).takeIf { it > 0 }?.let(db::buscar)
        foto = intent.getStringExtra(EXTRA_FOTO)?.let(::File)?.takeIf { it.exists() }

        b.toolbar.title = if (previo != null) "Editar gasto" else "Nuevo gasto"
        b.toolbar.setNavigationOnClickListener { salir() }
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() = salir()
        })
        if (previo != null) {
            b.toolbar.inflateMenu(R.menu.gasto)
            b.toolbar.setOnMenuItemClickListener { item ->
                when (item.itemId) {
                    R.id.accInformado -> alternarInformado()
                    R.id.accBorrar -> borrar()
                }
                true
            }
        }

        // Moneda: ARS por defecto, la lista sale de Configuración > Monedas
        val monedas = db.monedas().map { it.codigo }.toMutableList()
        previo?.moneda?.let { if (it !in monedas) monedas += it }
        b.ddMoneda.opciones(monedas)
        b.ddMoneda.setOnItemClickListener { _, _, _, _ -> actualizarPrefijo(); hayCambios = true }

        formaElegida = savedInstanceState?.getString("forma") ?: previo?.formaPago?.ifEmpty { null }
        armarChipsForma()

        b.tilFecha.setEndIconOnClickListener { elegirFecha() }
        b.btnGuardar.setOnClickListener { guardar() }
        b.btnRaw.setOnClickListener {
            val visible = b.rawText.visibility == View.VISIBLE
            b.rawText.visibility = if (visible) View.GONE else View.VISIBLE
            b.btnRaw.text = if (visible) "Ver texto reconocido" else "Ocultar texto reconocido"
        }

        if (savedInstanceState == null) {
            val g = previo
            if (g != null) cargar(g) else {
                b.edFecha.setText(Fmt.fecha(LocalDate.now()))
                b.ddMoneda.setText(Monedas.ARS, false)
            }
            foto?.let { procesar(it, conOcr = true) }
        } else {
            hayCambios = savedInstanceState.getBoolean("cambios")
            b.rawText.text = savedInstanceState.getString("raw").orEmpty()
            // Si se giró la pantalla mientras se leía, volver a leer
            foto?.let { procesar(it, conOcr = savedInstanceState.getBoolean("ocrPendiente")) }
        }
        b.btnRaw.visibility = if (b.rawText.text.isNullOrEmpty()) View.GONE else View.VISIBLE
        actualizarPrefijo()
        actualizarAvisoEstado()

        listOf(b.edTotal, b.edFecha, b.edComercio, b.edCuit).forEach { ed ->
            ed.doAfterTextChanged { if (ed.hasFocus()) hayCambios = true }
        }
        b.edTotal.doAfterTextChanged { b.tilTotal.error = null }
        b.edFecha.doAfterTextChanged { b.tilFecha.error = null }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putString("forma", formaElegida)
        outState.putBoolean("cambios", hayCambios)
        outState.putString("raw", b.rawText.text.toString())
        outState.putBoolean("ocrPendiente", ocrPendiente)
    }

    override fun onDestroy() {
        super.onDestroy()
        worker.shutdown()
        recognizer.close()
    }

    // ---------- Formulario ----------

    private fun cargar(g: Gasto) {
        b.edTotal.setText(Fmt.importe(g.total))
        b.ddMoneda.setText(g.moneda, false)
        b.edFecha.setText(Fmt.fecha(g.fecha))
        b.edComercio.setText(g.comercio)
        b.edCuit.setText(g.cuit)
        b.rawText.text = g.textoOcr
    }

    private fun armarChipsForma() {
        val formas = db.formasPago().toMutableList()
        formaElegida?.let { if (it !in formas) formas += it }   // forma borrada pero usada por este gasto
        b.chipsForma.removeAllViews()
        formas.forEach { f ->
            val chip = b.chipsForma.chipFiltro().apply {
                id = View.generateViewId()
                text = f
                isChecked = f == formaElegida
                setEnsureMinTouchTargetSize(true)
                setOnCheckedChangeListener { _, checked ->
                    if (checked) { formaElegida = f; b.errorForma.visibility = View.GONE; hayCambios = true }
                    else if (formaElegida == f) formaElegida = null
                }
            }
            b.chipsForma.addView(chip)
        }
    }

    private fun actualizarPrefijo() {
        val m = b.ddMoneda.text.toString()
        b.tilTotal.prefixText = (simbolos[m] ?: m) + " "
    }

    private fun actualizarAvisoEstado() {
        val g = previo ?: return
        b.toolbar.menu.findItem(R.id.accInformado)?.title =
            if (g.informado) "Marcar como no informado" else "Marcar como informado"
        if (foto != null) return
        val (texto, color, icono) = if (g.informado) {
            val cuando = g.informadoEn?.let {
                " el " + Fmt.fecha(Instant.ofEpochMilli(it).atZone(ZoneId.systemDefault()).toLocalDate())
            }.orEmpty()
            Triple("Informado$cuando", R.color.estado_informado, R.drawable.ic_check_circle)
        } else {
            Triple("Sin informar: se incluye en el próximo CSV", R.color.estado_pendiente, R.drawable.ic_pending)
        }
        mostrarAviso(texto, icono, color)
    }

    private fun mostrarAviso(texto: String, icono: Int? = null, color: Int? = null) {
        b.aviso.visibility = View.VISIBLE
        b.aviso.text = texto
        b.aviso.setCompoundDrawablesRelativeWithIntrinsicBounds(icono ?: 0, 0, 0, 0)
        b.aviso.compoundDrawableTintList = color?.let { ColorStateList.valueOf(ContextCompat.getColor(this, it)) }
    }

    private fun elegirFecha() {
        val actual = Fmt.parseFecha(b.edFecha.text.toString()) ?: LocalDate.now()
        val picker = MaterialDatePicker.Builder.datePicker()
            .setTitleText("Fecha del ticket")
            .setSelection(actual.utcMillis())
            .build()
        picker.addOnPositiveButtonClickListener { ms ->
            b.edFecha.setText(Fmt.fecha(ms.utcLocalDate()))
            hayCambios = true
        }
        picker.show(supportFragmentManager, "fecha")
    }

    private fun guardar() {
        val total = TicketParser.parseAmount(b.edTotal.text.toString())
        val fecha = Fmt.parseFecha(b.edFecha.text.toString())
        val forma = formaElegida
        b.tilTotal.error = if (total == null || total <= 0) "Ingresá el total" else null
        b.tilFecha.error = if (fecha == null) "Fecha inválida" else null
        b.errorForma.visibility = if (forma == null) View.VISIBLE else View.GONE
        if (total == null || total <= 0 || fecha == null || forma == null) {
            if (total == null || total <= 0) b.edTotal.requestFocus()
            return
        }
        val p = previo
        val g = Gasto(
            id = p?.id ?: 0,
            fecha = fecha,
            comercio = b.edComercio.text.toString().trim(),
            cuit = b.edCuit.text.toString().trim(),
            total = total,
            moneda = b.ddMoneda.text.toString().ifEmpty { Monedas.ARS },
            formaPago = forma,
            textoOcr = b.rawText.text.toString(),
            creado = p?.creado ?: System.currentTimeMillis(),
            informado = p?.informado ?: false,
            informadoEn = p?.informadoEn,
        )
        if (p != null) db.actualizar(g) else db.insertar(g)
        Toast.makeText(this, if (p != null) "Gasto actualizado" else "Gasto guardado", Toast.LENGTH_SHORT).show()
        foto?.delete()
        finish()
    }

    private fun alternarInformado() {
        val g = previo ?: return
        db.marcarInformados(listOf(g.id), !g.informado)
        previo = db.buscar(g.id)
        actualizarAvisoEstado()
        Toast.makeText(this, if (!g.informado) "Marcado como informado" else "Marcado como no informado", Toast.LENGTH_SHORT).show()
    }

    private fun borrar() {
        val g = previo ?: return
        MaterialAlertDialogBuilder(this)
            .setTitle("¿Borrar este gasto?")
            .setMessage("${Fmt.fecha(g.fecha)} · ${Fmt.monto(g.total, g.moneda, simbolos)}\nNo se puede deshacer.")
            .setPositiveButton("Borrar") { _, _ ->
                db.borrar(g.id)
                Toast.makeText(this, "Gasto borrado", Toast.LENGTH_SHORT).show()
                finish()
            }
            .setNegativeButton("Cancelar", null)
            .show()
    }

    private fun salir() {
        val nuevoConDatos = previo == null && (foto != null || b.edTotal.text?.isNotEmpty() == true)
        if (!hayCambios && !nuevoConDatos) { finish(); return }
        MaterialAlertDialogBuilder(this)
            .setTitle(if (previo == null) "¿Descartar este gasto?" else "¿Descartar los cambios?")
            .setPositiveButton("Descartar") { _, _ -> foto?.takeIf { previo == null }?.delete(); finish() }
            .setNegativeButton("Seguir editando", null)
            .show()
    }

    // ---------- Imagen y OCR ----------

    private fun procesar(file: File, conOcr: Boolean) {
        b.cardFoto.visibility = View.VISIBLE
        b.leyendo.visibility = if (conOcr) View.VISIBLE else View.GONE
        ocrPendiente = conOcr
        // Decodificar reducido y en segundo plano: una foto de 50 MP entera no entra en memoria
        worker.execute {
            val bmp = try {
                cargarImagen(file, 3000)
            } catch (t: Throwable) {
                Log.e("TicketOCR", "No se pudo abrir la imagen", t)
                null
            }
            runOnUiThread {
                if (isDestroyed) return@runOnUiThread
                if (bmp == null) {
                    ocrPendiente = false
                    b.leyendo.visibility = View.GONE
                    mostrarAviso("No se pudo abrir la imagen. Completá los datos a mano.", R.drawable.ic_info)
                    return@runOnUiThread
                }
                b.foto.setImageBitmap(bmp)
                if (conOcr) reconocer(bmp)
            }
        }
    }

    private fun reconocer(bmp: Bitmap) {
        recognizer.process(InputImage.fromBitmap(bmp, 0))
            .addOnSuccessListener { result ->
                val lines = result.textBlocks.flatMap { block ->
                    block.lines.map { l ->
                        val r = l.boundingBox
                        OcrLine(l.text, r?.left ?: 0, r?.top ?: 0, r?.right ?: 0, r?.bottom ?: 0)
                    }
                }
                val data = TicketParser.parse(lines)
                // No pisar lo que la persona ya haya escrito mientras se leía
                if (b.edComercio.text.isNullOrEmpty()) b.edComercio.setText(data.comercio.orEmpty())
                if (b.edCuit.text.isNullOrEmpty()) b.edCuit.setText(data.cuit.orEmpty())
                if (b.edTotal.text.isNullOrEmpty()) b.edTotal.setText(data.total?.let { Fmt.importe(it) }.orEmpty())
                data.fecha?.let { if (!hayCambios) b.edFecha.setText(it) }
                b.rawText.text = lines.sortedBy { it.top }.joinToString("\n") { it.text }
                b.btnRaw.visibility = if (lines.isEmpty()) View.GONE else View.VISIBLE

                val faltan = listOfNotNull(
                    "comercio".takeIf { data.comercio == null },
                    "fecha (quedó la de hoy)".takeIf { data.fecha == null },
                    "total".takeIf { data.total == null },
                )
                when {
                    lines.isEmpty() -> mostrarAviso("No se reconoció texto. Probá con más luz y la foto de frente.", R.drawable.ic_info)
                    faltan.isEmpty() -> mostrarAviso("Ticket leído. Elegí la forma de pago y revisá los datos.", R.drawable.ic_check_circle)
                    else -> mostrarAviso("No encontré: ${faltan.joinToString(", ")}. Completalo a mano.", R.drawable.ic_info)
                }
            }
            .addOnFailureListener { e ->
                Log.e("TicketOCR", "Error de OCR", e)
                mostrarAviso("Error de OCR: ${e.message}", R.drawable.ic_info)
            }
            .addOnCompleteListener { ocrPendiente = false; b.leyendo.visibility = View.GONE }
    }

    /** Decodifica con el lado mayor ≤ maxLado (aprox.) y rota según EXIF. */
    private fun cargarImagen(file: File, maxLado: Int): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.absolutePath, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        var sample = 1
        while (maxOf(bounds.outWidth, bounds.outHeight) / sample > maxLado) sample *= 2

        var bmp: Bitmap? = null
        while (bmp == null && sample <= 16) {
            bmp = try {
                BitmapFactory.decodeFile(file.absolutePath, BitmapFactory.Options().apply { inSampleSize = sample })
                    ?: return null
            } catch (oom: OutOfMemoryError) {
                sample *= 2
                null
            }
        }
        bmp ?: return null
        val rotation = runCatching { ExifInterface(file.absolutePath).rotationDegrees }.getOrDefault(0)
        if (rotation == 0) return bmp
        val rotated = Bitmap.createBitmap(
            bmp, 0, 0, bmp.width, bmp.height, Matrix().apply { postRotate(rotation.toFloat()) }, true
        )
        if (rotated !== bmp) bmp.recycle()
        return rotated
    }
}
