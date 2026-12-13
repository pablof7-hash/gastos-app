package ar.editoria

import android.net.Uri
import android.os.Environment
import android.provider.DocumentsContract
import java.io.File

/** Utilidades de carpetas y archivos de imagen. */
object Archivos {
    private val EXT = setOf("jpg", "jpeg", "png", "webp")

    fun esImagen(f: File) = f.isFile && !f.name.startsWith(".") && f.extension.lowercase() in EXT

    /** Convierte el Uri de árbol del selector de carpetas en una ruta real (almacenamiento interno o tarjeta SD). */
    fun rutaDeArbol(uri: Uri): File? {
        val id = try { DocumentsContract.getTreeDocumentId(uri) } catch (e: Exception) { return null }
        val i = id.indexOf(':')
        if (i < 0) return null
        val vol = id.substring(0, i)
        val sub = id.substring(i + 1)
        val base = if (vol == "primary") Environment.getExternalStorageDirectory() else File("/storage/$vol")
        if (!base.exists()) return null
        return if (sub.isEmpty()) base else File(base, sub)
    }

    fun imagenes(dir: File): List<File> =
        (dir.listFiles() ?: emptyArray()).filter { esImagen(it) }.sortedByDescending { it.lastModified() }

    /** Carpeta de salida: mismo nombre que la de origen + "EDITED", al lado de ella. */
    fun salida(origen: File): File = File(origen.parentFile ?: origen, origen.name + "EDITED")

    /** Nombre libre en [dir]: conserva el nombre original y agrega _2, _3... si ya existe. */
    fun destino(dir: File, nombre: String): File {
        var f = File(dir, nombre)
        if (!f.exists()) return f
        val base = nombre.substringBeforeLast('.', nombre)
        val ext = nombre.substringAfterLast('.', "")
        var n = 2
        while (true) {
            f = File(dir, if (ext.isEmpty()) "${base}_$n" else "${base}_$n.$ext")
            if (!f.exists()) return f
            n++
        }
    }

    fun nombresEditados(origen: File): Set<String> =
        (salida(origen).listFiles() ?: emptyArray()).filter { esImagen(it) }
            .map { it.nameWithoutExtension.replace(Regex("_\\d+$"), "") }.toSet()

    /** Versiones ya editadas de [nombre] (más reciente primero). */
    fun editadas(origen: File, nombre: String): List<File> {
        val base = nombre.substringBeforeLast('.')
        return (salida(origen).listFiles() ?: emptyArray()).filter {
            esImagen(it) && it.nameWithoutExtension.replace(Regex("_\\d+$"), "") == base
        }.sortedByDescending { it.lastModified() }
    }
}
