package ar.editoria

import android.Manifest
import android.annotation.SuppressLint
import android.app.Dialog
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.Typeface
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.Settings
import android.text.InputType
import android.text.method.PasswordTransformationMethod
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.ViewOutlineProvider
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.RecyclerView
import java.io.File

class MainActivity : AppCompatActivity() {
    private lateinit var prefs: Prefs
    private var origen: File? = null
    private var lista: List<File> = emptyList()
    private var editados: Set<String> = emptySet()
    private val seleccion = LinkedHashSet<File>()
    private var estabaActivo = false
    private var resumen = ""

    private lateinit var tvCarpeta: TextView
    private lateinit var tvCarpetaSub: TextView
    private lateinit var etPrompt: EditText
    private lateinit var filaRecientes: LinearLayout
    private lateinit var scrollRecientes: HorizontalScrollView
    private lateinit var tvContador: TextView
    private lateinit var rv: RecyclerView
    private lateinit var tvVacio: TextView
    private lateinit var tvResumen: TextView
    private lateinit var btnEditar: LinearLayout
    private lateinit var panelProgreso: LinearLayout
    private lateinit var tvProgreso: TextView
    private lateinit var barra: ProgressBar
    private val adaptador = Adaptador()

    private val elegirCarpeta = registerForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri == null) return@registerForActivityResult
        val f = Archivos.rutaDeArbol(uri)
        if (f == null || !f.isDirectory) {
            Toast.makeText(this, "No pude acceder a esa carpeta. Elegí una del almacenamiento interno o de la tarjeta SD.", Toast.LENGTH_LONG).show()
            return@registerForActivityResult
        }
        prefs.carpeta = f.absolutePath
        abrirCarpeta(f)
    }

    override fun onCreate(savedInstanceState: android.os.Bundle?) {
        super.onCreate(savedInstanceState)
        prefs = Prefs(this)
        setContentView(construir())
        etPrompt.setText(prefs.prompt)
        recientes()
        val g = prefs.carpeta
        if (g.isNotEmpty() && File(g).isDirectory && tienePermisoArchivos()) abrirCarpeta(File(g)) else actualizarBoton()
    }

    override fun onStart() {
        super.onStart()
        Trabajo.alCambiar = { refrescar() }
        estabaActivo = Trabajo.activo
        refrescar()
    }

    override fun onStop() {
        Trabajo.alCambiar = null
        prefs.prompt = etPrompt.text.toString()
        super.onStop()
    }

    // ---------------------------------------------------------------- UI

    @SuppressLint("SetTextI18n")
    private fun construir(): View {
        val raiz = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setBackgroundColor(BG) }

        // Encabezado
        val cab = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        cab.addView(ImageView(this).apply {
            setImageResource(R.drawable.ic_chispa); setColorFilter(Color.WHITE); setPadding(dp(9), dp(9), dp(9), dp(9))
            background = degradado(14)
        }, LinearLayout.LayoutParams(dp(40), dp(40)).apply { marginEnd = dp(12) })
        val tit = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        tit.addView(texto("Editor IA", 22f, TX, true))
        tit.addView(texto("Editá fotos por lote con OpenAI", 12.5f, MU))
        cab.addView(tit, LinearLayout.LayoutParams(0, WRAP, 1f))
        cab.addView(botonIcono(R.drawable.ic_ajustes, "Ajustes") { dialogoAjustes() })
        raiz.agregar(cab, l = 16, t = 14, r = 16, b = 12)

        // Carpeta
        val cCarpeta = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(14), dp(12), dp(14), dp(12))
            background = ripple(fondo(SF, 18, BD)); isClickable = true
            setOnClickListener { pedirCarpeta() }
        }
        cCarpeta.addView(ImageView(this).apply {
            setImageResource(R.drawable.ic_carpeta); setColorFilter(CIAN); setPadding(dp(9), dp(9), dp(9), dp(9))
            background = fondo(SF2, 12)
        }, LinearLayout.LayoutParams(dp(40), dp(40)).apply { marginEnd = dp(12) })
        val colC = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        colC.addView(texto("CARPETA DE ORIGEN", 11f, MU, true).apply { letterSpacing = 0.08f })
        tvCarpeta = texto("Elegí una carpeta", 16f, TX, true).apply { maxLines = 1; ellipsize = android.text.TextUtils.TruncateAt.END }
        colC.addView(tvCarpeta)
        tvCarpetaSub = texto("", 12f, MU).apply { maxLines = 1; ellipsize = android.text.TextUtils.TruncateAt.END }
        colC.addView(tvCarpetaSub)
        cCarpeta.addView(colC, LinearLayout.LayoutParams(0, WRAP, 1f))
        cCarpeta.addView(texto("Cambiar", 13f, VIOLETA, true))
        raiz.agregar(cCarpeta, l = 16, r = 16, b = 10)

        // Prompt
        val cPrompt = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(14), dp(12), dp(14), dp(12))
            background = fondo(SF, 18, BD)
        }
        cPrompt.addView(texto("INSTRUCCIÓN DE EDICIÓN", 11f, MU, true).apply { letterSpacing = 0.08f })
        etPrompt = EditText(this).apply {
            hint = "Ej: pasá la foto a blanco y negro con estilo de cine clásico"
            setHintTextColor(MU); setTextColor(TX); setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, 15f)
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
            minLines = 2; maxLines = 4; gravity = Gravity.TOP
            background = fondo(SF2, 12); setPadding(dp(12), dp(10), dp(12), dp(10))
        }
        cPrompt.agregar(etPrompt, t = 8)
        scrollRecientes = HorizontalScrollView(this).apply { isHorizontalScrollBarEnabled = false; visibility = View.GONE }
        filaRecientes = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        scrollRecientes.addView(filaRecientes)
        cPrompt.agregar(scrollRecientes, t = 8)
        raiz.agregar(cPrompt, l = 16, r = 16, b = 8)

        // Encabezado de la grilla
        val cg = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        val colG = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        colG.addView(texto("Imágenes", 16f, TX, true))
        tvContador = texto("", 12f, MU)
        colG.addView(tvContador)
        cg.addView(colG, LinearLayout.LayoutParams(0, WRAP, 1f))
        cg.addView(accion("Todas") { if (!Trabajo.activo) { seleccion.clear(); seleccion.addAll(lista); adaptador.notifyDataSetChanged(); actualizarBoton() } })
        cg.addView(accion("Ninguna") { if (!Trabajo.activo) { seleccion.clear(); adaptador.notifyDataSetChanged(); actualizarBoton() } })
        raiz.agregar(cg, l = 20, r = 12, t = 4, b = 4)

        // Grilla
        val marco = FrameLayout(this)
        rv = RecyclerView(this).apply {
            layoutManager = GridLayoutManager(this@MainActivity, 3)
            adapter = adaptador
            clipToPadding = false
            setPadding(dp(12), dp(2), dp(12), dp(8))
            itemAnimator = null
        }
        marco.addView(rv, FrameLayout.LayoutParams(MATCH, MATCH))
        tvVacio = texto("Elegí una carpeta con fotos para empezar", 14f, MU).apply { gravity = Gravity.CENTER; setPadding(dp(32), 0, dp(32), 0) }
        marco.addView(tvVacio, FrameLayout.LayoutParams(MATCH, MATCH))
        raiz.agregar(marco, alto = 0, peso = 1f)

        // Pie: resumen + botón / progreso
        val pie = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(10), dp(16), dp(14))
            background = fondo(SF, 0)
        }
        tvResumen = texto("", 13f, MU).apply { visibility = View.GONE; gravity = Gravity.CENTER }
        pie.agregar(tvResumen, b = 8)
        btnEditar = boton("Elegí imágenes", true, R.drawable.ic_chispa) { editar() }
        pie.agregar(btnEditar)
        panelProgreso = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; visibility = View.GONE }
        tvProgreso = texto("", 14f, TX, true)
        panelProgreso.agregar(tvProgreso, b = 8)
        barra = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
            progressTintList = android.content.res.ColorStateList.valueOf(VIOLETA)
            progressBackgroundTintList = android.content.res.ColorStateList.valueOf(SF2)
        }
        panelProgreso.agregar(barra, alto = dp(6))
        panelProgreso.agregar(boton("Cancelar", false, R.drawable.ic_cerrar) { Trabajo.cancelar(); refrescar() }, t = 10)
        pie.agregar(panelProgreso)
        raiz.agregar(pie)
        return raiz
    }

    private fun accion(t: String, f: () -> Unit) = texto(t, 13f, VIOLETA, true).apply {
        setPadding(dp(10), dp(8), dp(10), dp(8)); isClickable = true; setOnClickListener { f() }
    }

    private fun recientes() {
        filaRecientes.removeAllViews()
        val r = prefs.recientes()
        scrollRecientes.visibility = if (r.isEmpty()) View.GONE else View.VISIBLE
        r.forEach { p ->
            val corto = if (p.length > 34) p.take(33) + "…" else p
            filaRecientes.addView(chip(corto, false) { etPrompt.setText(p); etPrompt.setSelection(p.length) },
                LinearLayout.LayoutParams(WRAP, WRAP).apply { marginEnd = dp(6) })
        }
    }

    // ---------------------------------------------------------------- Carpeta y permisos

    private fun tienePermisoArchivos(): Boolean =
        if (Build.VERSION.SDK_INT >= 30) Environment.isExternalStorageManager()
        else checkSelfPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED

    private fun pedirPermisoArchivos(luego: () -> Unit) {
        if (tienePermisoArchivos()) { luego(); return }
        confirmar("Acceso a los archivos",
            "Para leer tus fotos y crear la carpeta \"…EDITED\" al lado de la original, la app necesita el permiso \"Acceso a todos los archivos\". Se abre la pantalla de Ajustes: activalo y volvé.",
            "Dar permiso") {
            if (Build.VERSION.SDK_INT >= 30) {
                try { startActivity(Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION, Uri.parse("package:$packageName"))) }
                catch (e: Exception) { startActivity(Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION)) }
            } else requestPermissions(arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE, Manifest.permission.WRITE_EXTERNAL_STORAGE), 7)
        }
    }

    private fun pedirCarpeta() {
        if (Trabajo.activo) return
        pedirPermisoArchivos { elegirCarpeta.launch(null) }
    }

    private fun abrirCarpeta(dir: File) {
        origen = dir
        seleccion.clear()
        tvCarpeta.text = dir.name
        tvCarpetaSub.text = "Buscando imágenes…"
        Thread {
            val l = Archivos.imagenes(dir)
            val e = Archivos.nombresEditados(dir)
            runOnUiThread {
                if (origen != dir) return@runOnUiThread
                lista = l; editados = e
                tvCarpetaSub.text = "${l.size} imagen(es) · salida: ${Archivos.salida(dir).name}"
                tvVacio.text = "No hay imágenes (jpg, png o webp) en esta carpeta"
                actualizarLista()
            }
        }.start()
    }

    private fun actualizarLista() {
        tvVacio.visibility = if (lista.isEmpty()) View.VISIBLE else View.GONE
        adaptador.notifyDataSetChanged()
        actualizarBoton()
    }

    private fun actualizarBoton() {
        tvContador.text = if (lista.isEmpty()) "" else "${seleccion.size} de ${lista.size} seleccionadas"
        val n = seleccion.size
        val t = when (n) { 0 -> "Elegí imágenes"; 1 -> "Editar 1 imagen"; else -> "Editar $n imágenes (lote)" }
        (btnEditar.findViewWithTag<TextView>("t")).text = t
        btnEditar.alpha = if (n == 0) 0.45f else 1f
    }

    // ---------------------------------------------------------------- Ejecución

    private fun editar() {
        val dir = origen
        val n = seleccion.size
        val prompt = etPrompt.text.toString().trim()
        when {
            dir == null -> { Toast.makeText(this, "Primero elegí una carpeta", Toast.LENGTH_SHORT).show(); return }
            n == 0 -> { Toast.makeText(this, "Tocá las fotos que querés editar", Toast.LENGTH_SHORT).show(); return }
            prompt.isEmpty() -> { Toast.makeText(this, "Escribí la instrucción de edición", Toast.LENGTH_SHORT).show(); etPrompt.requestFocus(); return }
            prefs.apiKey.isEmpty() -> { Toast.makeText(this, "Cargá tu API key de OpenAI", Toast.LENGTH_SHORT).show(); dialogoAjustes(); return }
        }
        if (dir == null) return
        pedirPermisoArchivos {
            val cal = Prefs.CALIDADES.first { it.first == prefs.calidad }.second.lowercase()
            confirmar(if (n == 1) "Editar 1 imagen" else "Editar $n imágenes",
                "Se enviará${if (n == 1) "" else "n"} a OpenAI con el modelo ${prefs.modelo} (calidad $cal). Cada imagen consume crédito de tu cuenta.\n\nResultado en:\n${Archivos.salida(dir).absolutePath}",
                "Editar") { lanzar(dir, prompt) }
        }
    }

    private fun lanzar(dir: File, prompt: String) {
        if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED)
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 8)
        prefs.prompt = prompt
        prefs.agregarReciente(prompt)
        recientes()
        resumen = ""
        val items = lista.filter { it in seleccion }.map { Item(it) }
        estabaActivo = true
        EditService.iniciar(this, items, prompt, dir)
        refrescar()
    }

    private fun refrescar() {
        val act = Trabajo.activo
        if (estabaActivo && !act) {
            estabaActivo = false
            val ok = Trabajo.correctos(); val er = Trabajo.errores()
            resumen = (if (Trabajo.cancelado) "Cancelado · " else "") + "$ok editada(s)" + (if (er > 0) " · $er con error (tocá la imagen con el aviso rojo)" else "") +
                (if (ok > 0) "\nGuardadas en ${origen?.let { Archivos.salida(it).absolutePath } ?: ""}" else "")
            origen?.let { d -> Thread { val e = Archivos.nombresEditados(d); runOnUiThread { editados = e; adaptador.notifyDataSetChanged() } }.start() }
        }
        estabaActivo = act
        btnEditar.visibility = if (act) View.GONE else View.VISIBLE
        panelProgreso.visibility = if (act) View.VISIBLE else View.GONE
        if (act) {
            val total = Trabajo.items.size
            val h = Trabajo.hechos()
            tvProgreso.text = if (Trabajo.cancelado) "Cancelando…" else "Editando ${minOf(h + 1, total)} de $total"
            barra.max = total; barra.progress = h
        }
        tvResumen.text = resumen
        tvResumen.visibility = if (resumen.isEmpty() || act) View.GONE else View.VISIBLE
        adaptador.notifyDataSetChanged()
    }

    private fun itemDe(f: File): Item? = Trabajo.items.firstOrNull { it.archivo == f }

    // ---------------------------------------------------------------- Grilla

    private inner class Celda(c: Context) : FrameLayout(c) {
        val img = ImageView(c).apply { scaleType = ImageView.ScaleType.CENTER_CROP }
        val velo = View(c)
        val marca = ImageView(c).apply { setImageResource(R.drawable.ic_check); setColorFilter(Color.WHITE); setPadding(dp(3), dp(3), dp(3), dp(3)) }
        val estado = ImageView(c).apply { setPadding(dp(3), dp(3), dp(3), dp(3)) }
        val girando = ProgressBar(c).apply {
            indeterminateTintList = android.content.res.ColorStateList.valueOf(Color.WHITE)
            visibility = View.GONE
        }

        init {
            background = fondo(SF2, 12)
            outlineProvider = ViewOutlineProvider.BACKGROUND
            clipToOutline = true
            addView(img, LayoutParams(MATCH, MATCH))
            addView(velo, LayoutParams(MATCH, MATCH))
            addView(marca, LayoutParams(dp(24), dp(24), Gravity.TOP or Gravity.END).apply { setMargins(0, dp(6), dp(6), 0) })
            addView(estado, LayoutParams(dp(24), dp(24), Gravity.BOTTOM or Gravity.START).apply { setMargins(dp(6), 0, 0, dp(6)) })
            addView(girando, LayoutParams(dp(28), dp(28), Gravity.CENTER))
        }

        override fun onMeasure(w: Int, h: Int) = super.onMeasure(w, w)
    }

    private inner class Adaptador : RecyclerView.Adapter<RecyclerView.ViewHolder>() {
        override fun getItemCount() = lista.size
        override fun onCreateViewHolder(p: ViewGroup, t: Int): RecyclerView.ViewHolder {
            val c = Celda(p.context)
            c.layoutParams = RecyclerView.LayoutParams(MATCH, WRAP).apply { setMargins(dp(3), dp(3), dp(3), dp(3)) }
            return object : RecyclerView.ViewHolder(c) {}
        }

        override fun onBindViewHolder(h: RecyclerView.ViewHolder, i: Int) {
            val f = lista[i]
            val c = h.itemView as Celda
            Miniaturas.cargar(f, c.img)
            val sel = f in seleccion
            c.velo.setBackgroundColor(if (sel) 0x558B5CF6 else 0)
            c.marca.background = if (sel) degradado(12) else fondo(0x66000000, 12, 0x99FFFFFF.toInt())
            c.marca.visibility = if (sel) View.VISIBLE else View.GONE
            if (!sel) { c.marca.visibility = View.VISIBLE; c.marca.setColorFilter(Color.TRANSPARENT) } else c.marca.setColorFilter(Color.WHITE)
            val it = itemDe(f)
            c.girando.visibility = if (it?.estado == Estado.EDITANDO) View.VISIBLE else View.GONE
            c.velo.setBackgroundColor(if (it?.estado == Estado.EDITANDO) 0x99000000.toInt() else if (sel) 0x558B5CF6 else 0)
            when {
                it?.estado == Estado.ERROR -> { c.estado.visibility = View.VISIBLE; c.estado.setImageResource(R.drawable.ic_error); c.estado.setColorFilter(ROJO); c.estado.background = fondo(0xCC000000.toInt(), 12) }
                it?.estado == Estado.OK || f.nameWithoutExtension in editados -> { c.estado.visibility = View.VISIBLE; c.estado.setImageResource(R.drawable.ic_check); c.estado.setColorFilter(VERDE); c.estado.background = fondo(0xCC000000.toInt(), 12) }
                else -> c.estado.visibility = View.GONE
            }
            c.setOnClickListener {
                val e = itemDe(f)
                if (Trabajo.activo) return@setOnClickListener
                if (e?.estado == Estado.ERROR && e.mensaje.isNotEmpty()) { mostrarError(f, e.mensaje); return@setOnClickListener }
                if (!seleccion.remove(f)) seleccion.add(f)
                notifyItemChanged(h.bindingAdapterPosition)
                actualizarBoton()
            }
            c.setOnLongClickListener { vistaPrevia(f); true }
        }
    }

    private fun mostrarError(f: File, msg: String) {
        confirmar(f.name, msg, "Seleccionar") {
            seleccion.add(f); Trabajo.items.firstOrNull { it.archivo == f }?.estado = Estado.PENDIENTE
            adaptador.notifyDataSetChanged(); actualizarBoton()
        }
    }

    private fun vistaPrevia(f: File) {
        val dir = origen ?: return
        val editada = Archivos.editadas(dir, f.name).firstOrNull()
        val caja = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; background = fondo(SF, 20, BD); setPadding(dp(10), dp(10), dp(10), dp(14)) }
        val v = ImageView(this).apply { scaleType = ImageView.ScaleType.FIT_CENTER; outlineProvider = ViewOutlineProvider.BACKGROUND }
        val et = texto("", 13f, MU, true).apply { gravity = Gravity.CENTER }
        var mostrandoEditada = editada != null
        fun pintar() {
            val a = if (mostrandoEditada && editada != null) editada else f
            et.text = (if (a === editada) "EDITADA" else "ORIGINAL") + (if (editada != null) " · tocá la imagen para alternar" else "") + "\n" + (Imagen.dimensiones(a)?.let { "${it.first}×${it.second} px" } ?: "")
            Thread {
                val b = try { Imagen.decodificar(a, 1600) } catch (e: Throwable) { null }
                runOnUiThread { v.setImageBitmap(b) }
            }.start()
        }
        v.setOnClickListener { if (editada != null) { mostrandoEditada = !mostrandoEditada; pintar() } }
        caja.addView(v, LinearLayout.LayoutParams(MATCH, dp(420)))
        caja.agregar(et, t = 8)
        pintar()
        AlertDialog.Builder(this, R.style.Dialogo).setView(caja).create().show()
    }

    // ---------------------------------------------------------------- Diálogos

    private fun confirmar(titulo: String, msg: String, ok: String, alOk: () -> Unit) {
        val caja = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; background = fondo(SF, 22, BD); setPadding(dp(20), dp(20), dp(20), dp(16)) }
        caja.addView(texto(titulo, 18f, TX, true))
        caja.agregar(texto(msg, 14f, MU).apply { setLineSpacing(0f, 1.15f) }, t = 8, b = 16)
        val fila = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        lateinit var d: AlertDialog
        fila.agregar(boton("Cancelar", false) { d.dismiss() }, ancho = 0, peso = 1f, r = 8)
        fila.agregar(boton(ok, true) { d.dismiss(); alOk() }, ancho = 0, peso = 1f)
        caja.addView(fila)
        d = AlertDialog.Builder(this, R.style.Dialogo).setView(caja).create()
        d.show()
    }

    private fun dialogoAjustes() {
        val caja = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; background = fondo(SF, 22, BD); setPadding(dp(20), dp(20), dp(20), dp(16)) }
        caja.addView(texto("Ajustes", 20f, TX, true))

        fun etiqueta(t: String) = caja.agregar(texto(t.uppercase(), 11f, MU, true).apply { letterSpacing = 0.08f }, t = 16, b = 6)
        fun campo(valor: String, hint: String) = EditText(this).apply {
            setText(valor); setHintTextColor(MU); this.hint = hint; setTextColor(TX); setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, 14f)
            background = fondo(SF2, 12); setPadding(dp(12), dp(10), dp(12), dp(10)); setSingleLine()
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
        }

        etiqueta("API key de OpenAI")
        val clave = campo(prefs.apiKey, "sk-…").apply {
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
            transformationMethod = PasswordTransformationMethod.getInstance()
        }
        val filaK = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        filaK.addView(clave, LinearLayout.LayoutParams(0, WRAP, 1f))
        filaK.addView(accion("Ver") {
            val oculta = clave.transformationMethod != null
            clave.transformationMethod = if (oculta) null else PasswordTransformationMethod.getInstance()
            clave.setSelection(clave.text.length)
        })
        caja.addView(filaK)
        caja.agregar(texto("Se guarda solo en este teléfono y se usa únicamente para llamar a la API de OpenAI.", 11.5f, MU), t = 4)

        etiqueta("Modelo")
        val modelo = campo(prefs.modelo, "gpt-image-1")
        val filaM = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        Prefs.MODELOS.forEach { m -> filaM.addView(chip(m.removePrefix("gpt-image-"), prefs.modelo == m) { modelo.setText(m) }, LinearLayout.LayoutParams(WRAP, WRAP).apply { marginEnd = dp(6) }) }
        val hs = HorizontalScrollView(this).apply { isHorizontalScrollBarEnabled = false; addView(filaM) }
        caja.addView(modelo)
        caja.agregar(hs, t = 8)
        caja.agregar(texto("Modelos: 1 (recomendado, mejor fidelidad de rostros), 1.5 (más nuevo) y 1-mini (más barato). Podés escribir otro nombre.", 11.5f, MU), t = 6)

        etiqueta("Calidad")
        var cal = prefs.calidad
        val filaC = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        fun pintarCal() {
            filaC.removeAllViews()
            Prefs.CALIDADES.forEach { (k, n) -> filaC.addView(chip(n, cal == k) { cal = k; pintarCal() }, LinearLayout.LayoutParams(WRAP, WRAP).apply { marginEnd = dp(6) }) }
        }
        pintarCal(); caja.addView(filaC)

        etiqueta("Imágenes en paralelo")
        var par = prefs.paralelo
        val filaP = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        fun pintarPar() {
            filaP.removeAllViews()
            (1..3).forEach { n -> filaP.addView(chip("$n", par == n) { par = n; pintarPar() }, LinearLayout.LayoutParams(WRAP, WRAP).apply { marginEnd = dp(6) }) }
        }
        pintarPar(); caja.addView(filaP)

        caja.agregar(texto("La imagen resultante conserva siempre la resolución, proporción y orientación de la original. Personas y rasgos se protegen con instrucciones fijas y fidelidad alta de entrada.", 11.5f, MU), t = 16)

        val fila = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        lateinit var d: AlertDialog
        fila.agregar(boton("Cancelar", false) { d.dismiss() }, ancho = 0, peso = 1f, r = 8)
        fila.agregar(boton("Guardar", true) {
            prefs.apiKey = clave.text.toString(); prefs.modelo = modelo.text.toString(); prefs.calidad = cal; prefs.paralelo = par
            d.dismiss()
        }, ancho = 0, peso = 1f)
        caja.agregar(fila, t = 18)
        val sv = ScrollView(this).apply { addView(caja) }
        d = AlertDialog.Builder(this, R.style.Dialogo).setView(sv).create()
        d.show()
    }
}
