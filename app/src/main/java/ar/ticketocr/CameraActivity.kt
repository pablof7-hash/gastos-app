package ar.ticketocr

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.util.Log
import android.view.View
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.view.CameraController
import androidx.camera.view.LifecycleCameraController
import androidx.core.content.ContextCompat
import ar.ticketocr.databinding.ActivityCameraBinding
import java.io.File
import java.util.concurrent.Executors

/**
 * Cámara dentro de la app: se saca la foto y se pasa directo al formulario,
 * sin la pantalla de confirmación de la app de cámara del sistema.
 * Tocar la vista enfoca; pellizcar hace zoom (lo maneja CameraController).
 */
class CameraActivity : AppCompatActivity() {

    private lateinit var b: ActivityCameraBinding
    private var controller: LifecycleCameraController? = null
    private val io = Executors.newSingleThreadExecutor()
    private var capturando = false

    private val pedirPermiso = registerForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        if (ok) iniciarCamara() else mostrarSinPermiso()
    }

    private val elegirImagen = registerForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) copiarYAbrir(uri)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        b = ActivityCameraBinding.inflate(layoutInflater)
        setContentView(b.root)

        b.btnCerrar.setOnClickListener { finish() }
        b.btnDisparar.setOnClickListener { capturar() }
        b.btnGaleria.setOnClickListener { elegirImagen.launch("image/*") }
        b.btnManual.setOnClickListener { abrirFormulario(null) }
        b.btnPermiso.setOnClickListener {
            if (shouldShowRequestPermissionRationale(Manifest.permission.CAMERA)) {
                pedirPermiso.launch(Manifest.permission.CAMERA)
            } else {
                // Rechazado "para siempre": hay que ir a los ajustes del sistema
                startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", packageName, null)))
            }
        }

        if (tienePermiso()) iniciarCamara() else pedirPermiso.launch(Manifest.permission.CAMERA)
    }

    override fun onResume() {
        super.onResume()
        // Volviendo de los ajustes del sistema con el permiso ya dado
        if (controller == null && tienePermiso()) iniciarCamara()
    }

    override fun onDestroy() {
        super.onDestroy()
        io.shutdown()
    }

    private fun tienePermiso() =
        ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED

    private fun iniciarCamara() {
        b.sinPermiso.visibility = View.GONE
        b.ayuda.visibility = View.VISIBLE
        b.btnDisparar.isEnabled = true
        val c = LifecycleCameraController(this).apply {
            setEnabledUseCases(CameraController.IMAGE_CAPTURE)
            imageCaptureMode = ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY
            isTapToFocusEnabled = true
            isPinchToZoomEnabled = true
        }
        c.bindToLifecycle(this)
        b.preview.controller = c
        controller = c
    }

    private fun mostrarSinPermiso() {
        b.sinPermiso.visibility = View.VISIBLE
        b.ayuda.visibility = View.GONE
        b.btnDisparar.isEnabled = false
    }

    private fun capturar() {
        val c = controller ?: return
        if (capturando) return
        capturando = true
        b.btnDisparar.isEnabled = false
        b.progreso.visibility = View.VISIBLE
        // Destello breve como confirmación visual
        b.flash.animate().alpha(0.7f).setDuration(60).withEndAction {
            b.flash.animate().alpha(0f).setDuration(160).start()
        }.start()

        val dir = File(cacheDir, "photos").apply { mkdirs() }
        dir.listFiles { f -> f.name.endsWith(".jpg") }?.forEach { it.delete() }
        val file = File(dir, "ticket_${System.currentTimeMillis()}.jpg")
        c.takePicture(
            ImageCapture.OutputFileOptions.Builder(file).build(),
            ContextCompat.getMainExecutor(this),
            object : ImageCapture.OnImageSavedCallback {
                override fun onImageSaved(output: ImageCapture.OutputFileResults) = abrirFormulario(file)
                override fun onError(e: ImageCaptureException) {
                    Log.e("TicketOCR", "Error al capturar", e)
                    Toast.makeText(this@CameraActivity, "No se pudo sacar la foto: ${e.message}", Toast.LENGTH_LONG).show()
                    capturando = false
                    b.btnDisparar.isEnabled = true
                    b.progreso.visibility = View.GONE
                }
            },
        )
    }

    /** La imagen de la galería se copia al cache para no depender del permiso temporal del Uri. */
    private fun copiarYAbrir(uri: Uri) {
        b.progreso.visibility = View.VISIBLE
        io.execute {
            val file = File(File(cacheDir, "photos").apply { mkdirs() }, "galeria_${System.currentTimeMillis()}.jpg")
            val ok = runCatching {
                contentResolver.openInputStream(uri)!!.use { input -> file.outputStream().use { input.copyTo(it) } }
            }.isSuccess
            runOnUiThread {
                b.progreso.visibility = View.GONE
                if (ok) abrirFormulario(file)
                else Toast.makeText(this, "No se pudo abrir la imagen", Toast.LENGTH_LONG).show()
            }
        }
    }

    private fun abrirFormulario(foto: File?) {
        startActivity(Intent(this, GastoActivity::class.java).apply {
            foto?.let { putExtra(GastoActivity.EXTRA_FOTO, it.absolutePath) }
        })
        finish()
    }
}
