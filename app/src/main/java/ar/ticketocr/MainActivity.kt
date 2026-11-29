package ar.ticketocr

import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.net.Uri
import android.os.Bundle
import android.util.Log
import android.view.Menu
import android.view.MenuItem
import android.view.View
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.FileProvider
import androidx.exifinterface.media.ExifInterface
import ar.ticketocr.databinding.ActivityMainBinding
import ar.ticketocr.databinding.DialogExportBinding
import com.google.android.material.datepicker.MaterialDatePicker
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import java.io.File
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.concurrent.Executors

class MainActivity : AppCompatActivity() {

    private lateinit var b: ActivityMainBinding
    private lateinit var db: GastosDb
    private val recognizer by lazy { TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS) }
    private val worker = Executors.newSingleThreadExecutor()

    /** Archivo donde la app de cámara escribe la foto (sobrevive a la recreación de la Activity). */
    private var pendingPhotoPath: String? = null
    /** Id del gasto que se está editando, o null si es uno nuevo. */
    private var editingId: Long? = null

    private val takePicture =
        registerForActivityResult(ActivityResultContracts.TakePicture()) { ok ->
            // Varias apps de cámara devuelven RESULT_CANCELED aunque hayan guardado la foto:
            // lo que manda es si el archivo quedó escrito, no el código de resultado.
            val f = pendingPhotoPath?.let(::File)
            when {
                f != null && f.exists() && f.length() > 0 -> process(Uri.fromFile(f))
                ok -> b.status.text = "La cámara no devolvió la foto. Probá de nuevo o usá Galería."
                else -> b.status.text = "Foto cancelada."
            }
        }

    private val pickImage =
        registerForActivityResult(ActivityResultContracts.GetContent()) { uri ->
            if (uri != null) process(uri)
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        b = ActivityMainBinding.inflate(layoutInflater)
        setContentView(b.root)
        setSupportActionBar(b.toolbar)
        db = GastosDb.get(this)
        pendingPhotoPath = savedInstanceState?.getString("photo")
        editingId = savedInstanceState?.getLong("editing", -1L)?.takeIf { it > 0 }

        b.ddMoneda.opciones(Monedas.todas)
        b.ddMoneda.setOnItemClickListener { _, _, _, _ -> actualizarPrefijo() }
        b.ddFormaPago.setOnItemClickListener { _, _, _, _ -> b.tilFormaPago.error = null }
        b.tilFecha.setEndIconOnClickListener { elegirFecha() }

        b.btnCamera.setOnClickListener { openCamera() }
        b.btnGallery.setOnClickListener { pickImage.launch("image/*") }
        b.btnSave.setOnClickListener { guardar() }
        b.btnCancelEdit.setOnClickListener { resetForm() }
        b.btnExport.setOnClickListener { exportar() }
        b.btnRaw.setOnClickListener {
            b.rawText.visibility = if (b.rawText.visibility == View.VISIBLE) View.GONE else View.VISIBLE
        }
        b.chipsFiltro.setOnCheckedStateChangeListener { _, _ -> renderHistory() }

        if (savedInstanceState == null) resetForm() else modoEdicion(editingId != null)
    }

    override fun onResume() {
        super.onResume()
        // Puede haber cambiado en Configuración
        b.ddFormaPago.opciones(db.formasPago())
        actualizarPrefijo()
        renderHistory()
    }

    override fun onDestroy() {
        super.onDestroy()
        worker.shutdown()
        recognizer.close()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        pendingPhotoPath?.let { outState.putString("photo", it) }
        editingId?.let { outState.putLong("editing", it) }
    }

    override fun onCreateOptionsMenu(menu: Menu): Boolean {
        menuInflater.inflate(R.menu.main, menu)
        return true
    }

    override fun onOptionsItemSelected(item: MenuItem): Boolean = when (item.itemId) {
        R.id.menuReporte -> { startActivity(Intent(this, ReportActivity::class.java)); true }
        R.id.menuExport -> { exportar(); true }
        R.id.menuConfig -> { startActivity(Intent(this, SettingsActivity::class.java)); true }
        else -> super.onOptionsItemSelected(item)
    }

    // ---------- Captura y OCR ----------

    private fun openCamera() {
        val dir = File(cacheDir, "photos").apply { mkdirs() }
        // Borrar fotos viejas para no llenar el cache
        dir.listFiles { f -> f.name.endsWith(".jpg") }?.forEach { it.delete() }
        val file = File(dir, "ticket_${System.currentTimeMillis()}.jpg")
        val uri = FileProvider.getUriForFile(this, "$packageName.fileprovider", file)
        pendingPhotoPath = file.absolutePath
        try {
            takePicture.launch(uri)
        } catch (e: Exception) {
            toast("No se encontró una app de cámara")
        }
    }

    private fun process(uri: Uri) {
        b.progress.visibility = View.VISIBLE
        b.status.text = "Leyendo el ticket…"
        b.preview.setImageDrawable(null)

        // Decodificar fuera del hilo principal y reducido: una foto de 50 MP entera
        // no entra en memoria y hacía fallar el OCR sin aviso.
        worker.execute {
            val bmp = try {
                cargarImagen(uri, 3000)
            } catch (t: Throwable) {
                Log.e("TicketOCR", "No se pudo abrir la imagen", t)
                null
            }
            runOnUiThread {
                if (isDestroyed) return@runOnUiThread
                if (bmp == null) {
                    b.progress.visibility = View.GONE
                    b.status.text = "No se pudo abrir la imagen. Probá de nuevo."
                } else {
                    b.preview.setImageBitmap(bmp)
                    reconocer(bmp)
                }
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
                b.edComercio.setText(data.comercio.orEmpty())
                b.edCuit.setText(data.cuit.orEmpty())
                // Si no se encuentra la fecha se deja la que había (hoy por defecto)
                data.fecha?.let { b.edFecha.setText(it) }
                b.edTotal.setText(data.total?.let { Fmt.importe(it) }.orEmpty())
                b.rawText.text = lines.sortedBy { it.top }.joinToString("\n") { it.text }

                val missing = listOfNotNull(
                    "comercio".takeIf { data.comercio == null },
                    "fecha (quedó la de hoy)".takeIf { data.fecha == null },
                    "total".takeIf { data.total == null },
                )
                b.status.text = when {
                    lines.isEmpty() -> "No se reconoció texto. Probá con más luz y la foto de frente."
                    missing.isEmpty() -> "Listo. Elegí la forma de pago, revisá los datos y guardá."
                    else -> "No encontré: ${missing.joinToString(", ")}. Completalo a mano."
                }
            }
            .addOnFailureListener { e ->
                Log.e("TicketOCR", "Error de OCR", e)
                b.status.text = "Error de OCR: ${e.message}"
            }
            .addOnCompleteListener { b.progress.visibility = View.GONE }
    }

    /** Decodifica la imagen con el lado mayor ≤ maxLado (aprox.) y la rota según EXIF. */
    private fun cargarImagen(uri: Uri, maxLado: Int): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        var sample = 1
        while (maxOf(bounds.outWidth, bounds.outHeight) / sample > maxLado) sample *= 2

        var bmp: Bitmap? = null
        while (bmp == null && sample <= 16) {
            bmp = try {
                contentResolver.openInputStream(uri)?.use {
                    BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample })
                } ?: return null
            } catch (oom: OutOfMemoryError) {
                sample *= 2
                null
            }
        }
        bmp ?: return null

        val rotation = runCatching {
            contentResolver.openInputStream(uri)?.use { ExifInterface(it).rotationDegrees }
        }.getOrNull() ?: 0
        if (rotation == 0) return bmp
        val rotated = Bitmap.createBitmap(
            bmp, 0, 0, bmp.width, bmp.height, Matrix().apply { postRotate(rotation.toFloat()) }, true
        )
        if (rotated !== bmp) bmp.recycle()
        return rotated
    }

    // ---------- Formulario ----------

    private fun resetForm() {
        listOf(b.edComercio, b.edCuit, b.edTotal).forEach { it.setText("") }
        b.edFecha.setText(Fmt.fecha(LocalDate.now()))
        b.ddMoneda.setText(Monedas.ARS, false)   // siempre ARS por defecto
        b.ddFormaPago.setText("", false)
        listOf(b.tilFormaPago, b.tilTotal, b.tilFecha).forEach { it.error = null }
        b.preview.setImageDrawable(null)
        b.rawText.text = ""
        editingId = null
        modoEdicion(false)
        actualizarPrefijo()
    }

    private fun modoEdicion(editando: Boolean) {
        b.editingBanner.visibility = if (editando) View.VISIBLE else View.GONE
        b.btnCancelEdit.visibility = if (editando) View.VISIBLE else View.GONE
        b.btnSave.text = if (editando) "Guardar cambios" else "Guardar gasto"
    }

    private fun actualizarPrefijo() {
        b.tilTotal.prefixText = Monedas.simbolo(b.ddMoneda.text.toString()) + " "
    }

    private fun elegirFecha() {
        val actual = Fmt.parseFecha(b.edFecha.text.toString()) ?: LocalDate.now()
        val picker = MaterialDatePicker.Builder.datePicker()
            .setTitleText("Fecha del ticket")
            .setSelection(actual.utcMillis())
            .build()
        picker.addOnPositiveButtonClickListener { ms -> b.edFecha.setText(Fmt.fecha(ms.utcLocalDate())) }
        picker.show(supportFragmentManager, "fecha")
    }

    private fun guardar() {
        val total = TicketParser.parseAmount(b.edTotal.text.toString())
        val fecha = Fmt.parseFecha(b.edFecha.text.toString())
        val forma = b.ddFormaPago.text.toString().trim()
        b.tilTotal.error = if (total == null || total <= 0) "Total inválido" else null
        b.tilFecha.error = if (fecha == null) "Fecha inválida" else null
        b.tilFormaPago.error = if (forma.isEmpty()) "Elegí la forma de pago" else null
        if (total == null || total <= 0 || fecha == null || forma.isEmpty()) return

        val previo = editingId?.let(db::buscar)
        val g = Gasto(
            id = previo?.id ?: 0,
            fecha = fecha,
            comercio = b.edComercio.text.toString().trim(),
            cuit = b.edCuit.text.toString().trim(),
            total = total,
            moneda = b.ddMoneda.text.toString().ifEmpty { Monedas.ARS },
            formaPago = forma,
            textoOcr = b.rawText.text.toString(),
            creado = previo?.creado ?: System.currentTimeMillis(),
            informado = previo?.informado ?: false,
            informadoEn = previo?.informadoEn,
        )
        if (previo != null) db.actualizar(g) else db.insertar(g)
        toast(if (previo != null) "Gasto actualizado" else "Gasto guardado")
        resetForm()
        b.status.text = "Sacá una foto del siguiente ticket."
        renderHistory()
    }

    private fun editar(g: Gasto) {
        editingId = g.id
        b.edComercio.setText(g.comercio)
        b.edCuit.setText(g.cuit)
        b.edFecha.setText(Fmt.fecha(g.fecha))
        b.edTotal.setText(Fmt.importe(g.total))
        b.ddMoneda.setText(g.moneda, false)
        b.ddFormaPago.setText(g.formaPago, false)
        b.rawText.text = g.textoOcr
        b.preview.setImageDrawable(null)
        actualizarPrefijo()
        modoEdicion(true)
        b.status.text = if (g.informado) "Ojo: este gasto ya fue informado." else ""
        b.scroll.smoothScrollTo(0, 0)
    }

    // ---------- Historial ----------

    private fun renderHistory() {
        val soloPendientes = b.chipPendientes.isChecked
        val limite = 300
        val items = if (soloPendientes) db.pendientes(limite) else db.todos(limite)
        val pendientes = db.pendientes()
        val totalCount = db.contar(false)

        val porMoneda = pendientes.groupBy { it.moneda }
            .map { (m, l) -> "$m ${Fmt.importe(l.sumOf { it.total })}" }.joinToString(" · ")
        b.historyTotal.text = when {
            totalCount == 0 -> "Todavía no guardaste gastos."
            pendientes.isEmpty() -> "$totalCount gasto(s), todos informados."
            else -> "${pendientes.size} sin informar de $totalCount — $porMoneda"
        }

        b.historyList.removeAllViews()
        for (g in items) {
            val estado = if (g.informado) "✓ Informado" else "● Sin informar"
            val tv = TextView(this).apply {
                text = "${Fmt.fecha(g.fecha)}  ·  ${g.moneda} ${Fmt.importe(g.total)}  ·  ${g.formaPago.ifEmpty { "?" }}\n" +
                    g.comercio.ifEmpty { "(sin comercio)" } +
                    (if (g.cuit.isNotEmpty()) "  ·  CUIT ${g.cuit}" else "") +
                    "\n$estado"
                setPadding(0, 18, 0, 18)
                textSize = 15f
                if (g.informado) alpha = 0.6f
                setOnClickListener { opcionesGasto(g) }
            }
            b.historyList.addView(tv)
        }
        if (items.size == limite) {
            b.historyList.addView(TextView(this).apply { text = "Se muestran los $limite más recientes." })
        }
    }

    private fun opcionesGasto(g: Gasto) {
        val marcar = if (g.informado) "Marcar como NO informado" else "Marcar como informado"
        MaterialAlertDialogBuilder(this)
            .setTitle("${Fmt.fecha(g.fecha)} · ${g.moneda} ${Fmt.importe(g.total)}")
            .setItems(arrayOf("Editar", marcar, "Borrar")) { _, which ->
                when (which) {
                    0 -> editar(g)
                    1 -> { db.marcarInformados(listOf(g.id), !g.informado); renderHistory() }
                    2 -> MaterialAlertDialogBuilder(this)
                        .setMessage("¿Borrar este gasto?")
                        .setPositiveButton("Borrar") { _, _ ->
                            db.borrar(g.id)
                            if (editingId == g.id) resetForm()
                            renderHistory()
                        }
                        .setNegativeButton("Cancelar", null)
                        .show()
                }
            }
            .show()
    }

    // ---------- Exportación CSV ----------

    private fun exportar() {
        val fijos = listOf(Periodo.Todos, Periodo.UltimosDias(7), Periodo.UltimosDias(30), Periodo.EsteMes, Periodo.MesAnterior)
        val etiquetas = fijos.map { it.etiqueta } + "Elegir fechas…"
        var actual: Periodo = Periodo.Todos

        val v = DialogExportBinding.inflate(layoutInflater)
        v.ddPeriodo.opciones(etiquetas)
        v.ddPeriodo.setText(actual.etiqueta, false)

        val dialog = MaterialAlertDialogBuilder(this)
            .setTitle("Generar CSV")
            .setView(v.root)
            .setPositiveButton("Continuar", null)
            .setNegativeButton("Cancelar", null)
            .create()

        fun seleccion(): List<Gasto> {
            val (desde, hasta) = actual.limites(LocalDate.now())
            return db.pendientesEntre(desde, hasta)
        }

        fun refrescar() {
            val gs = seleccion()
            v.resumen.text = if (gs.isEmpty()) {
                "No hay gastos sin informar en este período."
            } else {
                "${gs.size} gasto(s) sin informar:\n" + gs.groupBy { it.moneda }
                    .map { (m, l) -> "  $m ${Fmt.importe(l.sumOf { it.total })}" }.joinToString("\n")
            }
            dialog.getButton(AlertDialog.BUTTON_POSITIVE)?.isEnabled = gs.isNotEmpty()
        }

        v.ddPeriodo.setOnItemClickListener { _, _, pos, _ ->
            if (pos < fijos.size) {
                actual = fijos[pos]
                refrescar()
            } else {
                val picker = rangoPicker("Período a exportar")
                picker.addOnPositiveButtonClickListener { sel ->
                    actual = Periodo.Rango(sel.first.utcLocalDate(), sel.second.utcLocalDate())
                    v.ddPeriodo.setText(actual.etiqueta, false)
                    refrescar()
                }
                // Si cancela, volver a mostrar el período que estaba
                picker.addOnDismissListener { v.ddPeriodo.setText(actual.etiqueta, false) }
                picker.show(supportFragmentManager, "rango")
            }
        }

        dialog.setOnShowListener {
            refrescar()
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                val gs = seleccion()
                if (gs.isEmpty()) return@setOnClickListener
                dialog.dismiss()
                preguntarMarcar(gs)
            }
        }
        dialog.show()
    }

    private fun preguntarMarcar(gs: List<Gasto>) {
        MaterialAlertDialogBuilder(this)
            .setTitle("¿Registrar como informados?")
            .setMessage(
                "Se van a exportar ${gs.size} gasto(s).\n\n" +
                    "Si los marcás como informados, no se van a incluir en los próximos CSV. " +
                    "Podés desmarcarlos después desde la lista."
            )
            .setPositiveButton("Sí, marcar") { _, _ -> generarCsv(gs, true) }
            .setNegativeButton("No, solo generar") { _, _ -> generarCsv(gs, false) }
            .setNeutralButton("Cancelar", null)
            .show()
    }

    private fun generarCsv(gs: List<Gasto>, marcar: Boolean) {
        val dir = File(cacheDir, "photos").apply { mkdirs() }
        dir.listFiles { f -> f.name.endsWith(".csv") }?.forEach { it.delete() }
        val nombre = "gastos_" + LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMdd_HHmmss")) + ".csv"
        val file = File(dir, nombre)
        try {
            file.writeText("﻿" + Csv.generar(gs))
        } catch (e: Exception) {
            toast("No se pudo generar el CSV: ${e.message}")
            return
        }
        if (marcar) {
            db.marcarInformados(gs.map { it.id }, true)
            renderHistory()
        }
        toast("${gs.size} gasto(s) exportados" + if (marcar) " y marcados como informados" else "")

        val uri = FileProvider.getUriForFile(this, "$packageName.fileprovider", file)
        startActivity(
            Intent.createChooser(
                Intent(Intent.ACTION_SEND).apply {
                    type = "text/csv"
                    putExtra(Intent.EXTRA_STREAM, uri)
                    putExtra(Intent.EXTRA_SUBJECT, nombre)
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }, "Compartir CSV"
            )
        )
    }

    private fun toast(msg: String) = Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()
}
