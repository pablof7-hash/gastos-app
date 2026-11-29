package ar.ticketocr

import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.net.Uri
import android.os.Bundle
import android.view.View
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.FileProvider
import androidx.exifinterface.media.ExifInterface
import ar.ticketocr.databinding.ActivityMainBinding
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import java.io.File
import java.text.NumberFormat
import java.util.Locale

class MainActivity : AppCompatActivity() {

    private lateinit var b: ActivityMainBinding
    private lateinit var store: TicketStore
    private val recognizer by lazy { TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS) }
    private val ars: NumberFormat = NumberFormat.getNumberInstance(Locale("es", "AR")).apply {
        minimumFractionDigits = 2; maximumFractionDigits = 2
    }
    private var pendingPhoto: Uri? = null

    private val takePicture =
        registerForActivityResult(ActivityResultContracts.TakePicture()) { ok ->
            val uri = pendingPhoto
            if (ok && uri != null) process(uri)
        }

    private val pickImage =
        registerForActivityResult(ActivityResultContracts.GetContent()) { uri ->
            if (uri != null) process(uri)
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        b = ActivityMainBinding.inflate(layoutInflater)
        setContentView(b.root)
        store = TicketStore(this)
        pendingPhoto = savedInstanceState?.getString("photo")?.let(Uri::parse)

        b.btnCamera.setOnClickListener { openCamera() }
        b.btnGallery.setOnClickListener { pickImage.launch("image/*") }
        b.btnSave.setOnClickListener { saveTicket() }
        b.btnExport.setOnClickListener { exportCsv() }
        b.btnRaw.setOnClickListener {
            b.rawText.visibility = if (b.rawText.visibility == View.VISIBLE) View.GONE else View.VISIBLE
        }
        renderHistory()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        pendingPhoto?.let { outState.putString("photo", it.toString()) }
    }

    private fun openCamera() {
        val dir = File(cacheDir, "photos").apply { mkdirs() }
        val file = File(dir, "ticket_${System.currentTimeMillis()}.jpg")
        val uri = FileProvider.getUriForFile(this, "$packageName.fileprovider", file)
        pendingPhoto = uri
        try {
            takePicture.launch(uri)
        } catch (e: Exception) {
            toast("No se encontró una app de cámara")
        }
    }

    private fun process(uri: Uri) {
        b.preview.setImageBitmap(loadPreview(uri))
        b.progress.visibility = View.VISIBLE
        b.status.text = "Leyendo el ticket…"

        val image = try {
            InputImage.fromFilePath(this, uri)
        } catch (e: Exception) {
            b.progress.visibility = View.GONE
            b.status.text = "No se pudo abrir la imagen: ${e.message}"
            return
        }

        recognizer.process(image)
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
                b.edFecha.setText(data.fecha.orEmpty())
                b.edTotal.setText(data.total?.let { ars.format(it) }.orEmpty())
                b.rawText.text = lines.sortedBy { it.top }.joinToString("\n") { it.text }

                val missing = listOfNotNull(
                    "comercio".takeIf { data.comercio == null },
                    "fecha".takeIf { data.fecha == null },
                    "total".takeIf { data.total == null },
                )
                b.status.text = when {
                    lines.isEmpty() -> "No se reconoció texto. Probá con más luz y la foto de frente."
                    missing.isEmpty() -> "Listo. Revisá los datos y guardá."
                    else -> "No encontré: ${missing.joinToString(", ")}. Completalo a mano."
                }
            }
            .addOnFailureListener { e -> b.status.text = "Error de OCR: ${e.message}" }
            .addOnCompleteListener { b.progress.visibility = View.GONE }
    }

    /** Imagen reducida y rotada según EXIF, solo para mostrar. */
    private fun loadPreview(uri: Uri): Bitmap? = try {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
        var sample = 1
        while (bounds.outWidth / sample > 1200 || bounds.outHeight / sample > 1200) sample *= 2
        val bmp = contentResolver.openInputStream(uri)?.use {
            BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample })
        }
        val rotation = contentResolver.openInputStream(uri)?.use {
            ExifInterface(it).rotationDegrees
        } ?: 0
        if (bmp != null && rotation != 0) {
            Bitmap.createBitmap(bmp, 0, 0, bmp.width, bmp.height, Matrix().apply { postRotate(rotation.toFloat()) }, true)
        } else bmp
    } catch (e: Exception) {
        null
    }

    private fun saveTicket() {
        val comercio = b.edComercio.text?.toString()?.trim().orEmpty()
        val total = b.edTotal.text?.toString()?.trim().orEmpty()
        if (comercio.isEmpty() && total.isEmpty()) {
            toast("No hay datos para guardar")
            return
        }
        store.add(
            SavedTicket(
                System.currentTimeMillis(), comercio,
                b.edCuit.text?.toString()?.trim().orEmpty(),
                b.edFecha.text?.toString()?.trim().orEmpty(), total,
                b.rawText.text?.toString().orEmpty(),
            )
        )
        toast("Ticket guardado")
        listOf(b.edComercio, b.edCuit, b.edFecha, b.edTotal).forEach { it.setText("") }
        b.preview.setImageDrawable(null)
        b.rawText.text = ""
        b.status.text = "Sacá una foto del siguiente ticket."
        renderHistory()
    }

    private fun renderHistory() {
        val items = store.all()
        b.historyList.removeAllViews()
        val sum = items.sumOf { TicketParser.parseAmount(it.total) ?: 0.0 }
        b.historyTotal.text =
            if (items.isEmpty()) "Todavía no guardaste tickets."
            else "${items.size} ticket(s) — Total: $ ${ars.format(sum)}"

        for (t in items) {
            val tv = TextView(this).apply {
                text = "${t.fecha.ifEmpty { "s/fecha" }}  ·  $ ${t.total.ifEmpty { "-" }}\n" +
                    t.comercio.ifEmpty { "(sin comercio)" } +
                    if (t.cuit.isNotEmpty()) "  ·  CUIT ${t.cuit}" else ""
                setPadding(0, 18, 0, 18)
                textSize = 15f
                setOnLongClickListener {
                    MaterialAlertDialogBuilder(this@MainActivity)
                        .setMessage("¿Borrar este ticket?")
                        .setPositiveButton("Borrar") { _, _ -> store.remove(t.id); renderHistory() }
                        .setNegativeButton("Cancelar", null)
                        .show()
                    true
                }
            }
            b.historyList.addView(tv)
        }
    }

    private fun exportCsv() {
        val items = store.all()
        if (items.isEmpty()) { toast("No hay tickets para exportar"); return }
        fun q(s: String) = "\"" + s.replace("\"", "\"\"") + "\""
        val csv = buildString {
            append("fecha;comercio;cuit;total;texto_ocr\r\n")
            items.forEach {
                // Una sola celda por ticket: los renglones del OCR se unen con " | "
                val texto = it.textoOcr.lines().map(String::trim).filter(String::isNotEmpty).joinToString(" | ")
                append("${q(it.fecha)};${q(it.comercio)};${q(it.cuit)};${q(it.total)};${q(texto)}\r\n")
            }
        }
        val dir = File(cacheDir, "photos").apply { mkdirs() }
        val file = File(dir, "tickets.csv").apply { writeText("﻿" + csv) }
        val uri = FileProvider.getUriForFile(this, "$packageName.fileprovider", file)
        startActivity(
            Intent.createChooser(
                Intent(Intent.ACTION_SEND).apply {
                    type = "text/csv"
                    putExtra(Intent.EXTRA_STREAM, uri)
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }, "Exportar tickets"
            )
        )
    }

    private fun toast(msg: String) = Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()
}
