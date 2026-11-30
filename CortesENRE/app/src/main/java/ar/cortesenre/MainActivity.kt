package ar.cortesenre

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.provider.Settings
import android.view.LayoutInflater
import android.view.View
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.LinearLayout
import android.widget.TextView
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import ar.cortesenre.databinding.ActivityMainBinding
import ar.cortesenre.databinding.ItemCorteBinding
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

class MainActivity : AppCompatActivity() {

    private lateinit var b: ActivityMainBinding
    private val prefs by lazy { getSharedPreferences("cortes", MODE_PRIVATE) }

    private var lat: Double? = null
    private var lon: Double? = null
    private var datos: Red.Datos? = null
    private var datosHora = 0L
    private var trabajo: Job? = null

    private val pedirPermiso = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { r ->
        if (r.values.any { it }) buscarConGps()
        else mostrarEstado("Sin permiso de ubicación. Podés buscar escribiendo una dirección.")
    }

    private val modoGps get() = b.modo.checkedButtonId == R.id.modoGps

    private val radioKm: Double
        get() = when (b.radios.checkedChipId) {
            R.id.r1 -> 1.0
            R.id.r5 -> 5.0
            else -> 2.0
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        b = ActivityMainBinding.inflate(layoutInflater)
        setContentView(b.root)

        b.toolbar.setOnMenuItemClickListener { item ->
            when (item.itemId) {
                R.id.actualizar -> refrescar()
                R.id.grafico -> abrirGrafico()
                R.id.mapaOficial -> WebActivity.abrirUrls(this, "Mapa oficial ENRE", Red.MAPA_OFICIAL)
                R.id.tablaEdenor -> WebActivity.abrirUrls(this, "Cortes EDENOR", Red.TABLA_EDENOR)
                R.id.tablaEdesur -> WebActivity.abrirUrls(this, "Cortes EDESUR", Red.TABLA_EDESUR)
                R.id.acerca -> acercaDe()
            }
            true
        }

        // Preferencias guardadas
        b.modo.check(if (prefs.getString("modo", "gps") == "dir") R.id.modoDireccion else R.id.modoGps)
        b.direccion.setText(prefs.getString("direccion", ""))
        b.radios.check(
            when (prefs.getFloat("radio", 2f)) {
                1f -> R.id.r1
                5f -> R.id.r5
                else -> R.id.r2
            }
        )
        actualizarModo()

        b.modo.addOnButtonCheckedListener { _, id, checked ->
            if (!checked) return@addOnButtonCheckedListener
            prefs.edit().putString("modo", if (id == R.id.modoGps) "gps" else "dir").apply()
            actualizarModo()
        }
        b.usarGps.setOnClickListener { buscarConGps() }
        b.buscar.setOnClickListener { buscarDireccion() }
        b.direccion.setOnEditorActionListener { _, action, _ ->
            if (action == EditorInfo.IME_ACTION_SEARCH) { buscarDireccion(); true } else false
        }
        b.radios.setOnCheckedStateChangeListener { _, _ ->
            prefs.edit().putFloat("radio", radioKm.toFloat()).apply()
            val la = lat; val lo = lon
            if (la != null && lo != null) consultar(la, lo, forzar = false)
        }
        b.swipe.setOnRefreshListener { refrescar() }
        b.verGrafico.setOnClickListener { abrirGrafico() }
        b.verMapa.setOnClickListener { abrirMapa(null, null) }

        // Arranque: repetir la última consulta
        if (savedInstanceState == null) {
            if (modoGps && tienePermiso()) buscarConGps()
            else if (!modoGps && prefs.contains("dirLat")) {
                val la = prefs.getFloat("dirLat", 0f).toDouble()
                val lo = prefs.getFloat("dirLon", 0f).toDouble()
                mostrarLugar(prefs.getString("dirDesc", "") ?: "")
                consultar(la, lo, forzar = true)
            }
        }
    }

    private fun actualizarModo() {
        b.panelDireccion.visibility = if (modoGps) View.GONE else View.VISIBLE
        b.usarGps.visibility = if (modoGps) View.VISIBLE else View.GONE
    }

    private fun refrescar() {
        if (modoGps) buscarConGps()
        else {
            val la = lat; val lo = lon
            if (la != null && lo != null) consultar(la, lo, forzar = true)
            else if (!b.direccion.text.isNullOrBlank()) buscarDireccion()
            else b.swipe.isRefreshing = false
        }
    }

    private fun tienePermiso() =
        ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED ||
            ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED

    private fun buscarConGps() {
        if (!tienePermiso()) {
            b.swipe.isRefreshing = false
            pedirPermiso.launch(
                arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION)
            )
            return
        }
        if (!Ubicacion.gpsActivado(this)) {
            b.swipe.isRefreshing = false
            MaterialAlertDialogBuilder(this)
                .setTitle("Ubicación desactivada")
                .setMessage("Activá la ubicación del teléfono para buscar cortes cerca tuyo, o escribí una dirección.")
                .setPositiveButton("Activar") { _, _ -> startActivity(Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS)) }
                .setNegativeButton("Cancelar", null)
                .show()
            return
        }
        trabajo?.cancel()
        trabajo = lifecycleScope.launch {
            cargando(true, "Obteniendo tu ubicación…")
            val loc = Ubicacion.actual(this@MainActivity)
            if (loc == null) {
                cargando(false)
                mostrarEstado("No se pudo obtener la ubicación. Probá al aire libre o buscá por dirección.")
                return@launch
            }
            mostrarLugar("Tu ubicación (±${loc.accuracy.toInt()} m)")
            launch {
                Ubicacion.direccionDe(this@MainActivity, loc.latitude, loc.longitude)?.let {
                    mostrarLugar("Tu ubicación: $it (±${loc.accuracy.toInt()} m)")
                }
            }
            consultarAhora(loc.latitude, loc.longitude, forzar = true)
        }
    }

    private fun buscarDireccion() {
        val texto = b.direccion.text?.toString()?.trim().orEmpty()
        if (texto.length < 3) {
            b.direccionLayout.error = "Escribí una dirección"
            b.swipe.isRefreshing = false
            return
        }
        b.direccionLayout.error = null
        (getSystemService(INPUT_METHOD_SERVICE) as InputMethodManager)
            .hideSoftInputFromWindow(b.direccion.windowToken, 0)
        trabajo?.cancel()
        trabajo = lifecycleScope.launch {
            cargando(true, "Buscando la dirección…")
            val lugar = Ubicacion.buscarDireccion(this@MainActivity, texto)
            if (lugar == null) {
                cargando(false)
                mostrarEstado("No se encontró \"$texto\". Probá agregando la localidad, por ejemplo: \"Av. Rivadavia 5000, CABA\".")
                return@launch
            }
            prefs.edit()
                .putString("direccion", texto)
                .putFloat("dirLat", lugar.lat.toFloat())
                .putFloat("dirLon", lugar.lon.toFloat())
                .putString("dirDesc", lugar.descripcion)
                .apply()
            mostrarLugar(lugar.descripcion)
            consultarAhora(lugar.lat, lugar.lon, forzar = true)
        }
    }

    private fun consultar(la: Double, lo: Double, forzar: Boolean) {
        trabajo?.cancel()
        trabajo = lifecycleScope.launch { consultarAhora(la, lo, forzar) }
    }

    private suspend fun consultarAhora(la: Double, lo: Double, forzar: Boolean) {
        lat = la; lon = lo
        try {
            var d = datos
            // Los datos del ENRE cambian cada 5 minutos: se reutilizan si tienen menos de 1 minuto
            if (d == null || forzar && System.currentTimeMillis() - datosHora > 60_000) {
                cargando(true, "Consultando cortes del ENRE…")
                d = Red.descargar()
                datos = d
                datosHora = System.currentTimeMillis()
            }
            val r = Analisis.analizar(la, lo, radioKm, d.mapa, d.tablas, d.mapa.obtenido)
            Estado.reporte = r
            cargando(false)
            mostrar(r)
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            cargando(false)
            mostrarEstado("No se pudieron descargar los datos del ENRE. Revisá la conexión y deslizá hacia abajo para reintentar.\n(${e.message})")
        }
    }

    private fun cargando(si: Boolean, msg: String? = null) {
        b.progreso.visibility = if (si) View.VISIBLE else View.GONE
        if (!si) b.swipe.isRefreshing = false
        if (msg != null) mostrarEstado(msg, error = false) else b.estado.visibility = View.GONE
    }

    private fun mostrarEstado(msg: String, error: Boolean = true) {
        b.estado.text = msg
        b.estado.setTextColor(
            if (error) ContextCompat.getColor(this, R.color.falla)
            else com.google.android.material.color.MaterialColors.getColor(b.estado, com.google.android.material.R.attr.colorOnSurfaceVariant)
        )
        b.estado.visibility = View.VISIBLE
    }

    private fun mostrarLugar(texto: String) {
        b.lugar.text = texto
        b.lugar.setCompoundDrawablesRelativeWithIntrinsicBounds(R.drawable.ic_place, 0, 0, 0)
        b.lugar.visibility = View.VISIBLE
    }

    private fun mostrar(r: Reporte) {
        b.resultados.visibility = View.VISIBLE

        // Totales
        fun total(e: Empresa, tv: TextView, det: TextView) {
            val t = r.tablas[e]
            val n = t?.sinSuministro ?: r.totalesMapa[e]
            tv.text = when {
                t?.noInforma == true -> "Sin datos"
                n != null -> Analisis.fmt(n)
                else -> "—"
            }
            det.text = buildString {
                append("usuarios sin luz")
                t?.ayer?.let { append("\nayer: ${Analisis.fmt(it)}") }
            }
        }
        total(Empresa.EDENOR, b.totalEdenor, b.detalleEdenor)
        total(Empresa.EDESUR, b.totalEdesur, b.detalleEdesur)
        val hora = r.tablas.values.map { it.ultimaActualizacion }.firstOrNull { it.isNotBlank() }
        b.actualizado.text = when {
            hora != null -> "Información del ENRE actualizada a las $hora hs"
            r.obtenido.isNotBlank() -> "Información del ENRE: ${r.obtenido}"
            else -> ""
        }

        // Fallas importantes
        b.listaFallas.removeAllViews()
        if (r.fallas.isEmpty()) {
            vacio(b.listaFallas, "No hay fallas importantes reportadas en este momento.")
        } else {
            r.fallas.take(12).forEach { f -> b.listaFallas.addView(itemFalla(f)) }
        }
        val cercanas = r.fallas.count { it.cercana }
        b.tituloFallas.text = if (cercanas > 0)
            "⚠ Fallas importantes ($cercanas cerca tuyo)" else "Fallas importantes"

        // Cortes cercanos
        val km = if (r.radioKm % 1.0 == 0.0) r.radioKm.toInt().toString() else r.radioKm.toString()
        val usuarios = r.cercanos.sumOf { it.usuariosEnRadio }
        b.tituloCercanos.text = if (r.cercanos.isEmpty()) "Cortes a menos de $km km"
        else "Cortes a menos de $km km: ${r.cercanos.size} (${Analisis.fmt(usuarios)} usuarios)"
        b.listaCercanos.removeAllViews()
        if (r.cercanos.isEmpty()) {
            vacio(b.listaCercanos, "✓ No hay cortes reportados a menos de $km km de esta ubicación.")
        } else {
            r.cercanos.forEach { g -> b.listaCercanos.addView(itemCercano(g)) }
        }

        // Programados por comunicado y preventivos
        b.listaProgramados.removeAllViews()
        if (r.programadosComunicado.isEmpty()) {
            vacio(b.listaProgramados, "No hay cortes programados por comunicado ni preventivos informados.")
        } else {
            r.programadosComunicado.forEach { (e, c) -> b.listaProgramados.addView(itemProgramado(e, c)) }
        }
    }

    private fun vacio(contenedor: LinearLayout, texto: String) {
        val tv = LayoutInflater.from(this).inflate(R.layout.item_vacio, contenedor, false) as TextView
        tv.text = texto
        contenedor.addView(tv)
    }

    private fun colorEmpresa(e: Empresa?) = ContextCompat.getColor(
        this, when (e) {
            Empresa.EDENOR -> R.color.edenor
            Empresa.EDESUR -> R.color.edesur
            null -> R.color.falla
        }
    )

    private fun itemCercano(g: GrupoCercano): View {
        val v = ItemCorteBinding.inflate(layoutInflater, b.listaCercanos, false)
        val c = colorEmpresa(g.empresa)
        v.barra.setBackgroundColor(c)
        v.etiqueta.setTextColor(c)
        v.etiqueta.text = "${g.empresa?.nombre ?: "?"} · ${g.tension.etiqueta}"
        v.distancia.text = Analisis.fmtKm(g.distanciaKm)
        v.titulo.text = listOf(g.localidad, g.partido).filter { it.isNotBlank() }.distinct().joinToString(" · ")
        v.detalle.text = buildString {
            append("${Analisis.fmt(g.usuariosEnRadio)} usuarios afectados")
            if (g.puntosEnRadio > 1) append(" en ${g.puntosEnRadio} puntos del radio")
            g.usuariosAlimentador?.let { if (it > g.usuariosEnRadio) append(" (${Analisis.fmt(it)} en todo el alimentador)") }
            if (g.normalizacion.isNotBlank()) append("\nNormalización estimada: ${g.normalizacion}")
            if (g.subestacion.isNotBlank() && g.subestacion != "S/D") append("\nSubestación ${g.subestacion}")
            if (g.alimentador.isNotBlank()) append(" · Alim. ${g.alimentador.removePrefix("R:")}")
        }
        v.card.setOnClickListener { abrirMapa(g.lat, g.lon) }
        return v.root
    }

    private fun itemFalla(f: FallaImportante): View {
        val v = ItemCorteBinding.inflate(layoutInflater, b.listaFallas, false)
        val rojo = ContextCompat.getColor(this, R.color.falla)
        v.card.setCardBackgroundColor(ContextCompat.getColor(this, R.color.falla_fondo))
        v.card.strokeColor = rojo
        v.barra.setBackgroundColor(rojo)
        v.etiqueta.setTextColor(rojo)
        v.etiqueta.text = "⚠ ${f.empresa?.nombre ?: ""}" + if (f.cercana) " · CERCA TUYO" else ""
        v.distancia.text = f.distanciaKm?.let { "a ${Analisis.fmtKm(it)}" } ?: ""
        v.distancia.setTextColor(rojo)
        val texto = ContextCompat.getColor(this, R.color.falla_texto)
        v.titulo.text = f.titulo
        v.titulo.setTextColor(texto)
        v.detalle.text = f.detalle
        v.detalle.setTextColor(texto)
        if (f.lat != null && f.lon != null) v.card.setOnClickListener { abrirMapa(f.lat, f.lon) }
        return v.root
    }

    private fun itemProgramado(e: Empresa, c: CorteTabla): View {
        val v = ItemCorteBinding.inflate(layoutInflater, b.listaProgramados, false)
        val col = colorEmpresa(e)
        v.barra.setBackgroundColor(col)
        v.etiqueta.setTextColor(col)
        v.etiqueta.text = "${e.nombre} · ${c.tipo.titulo}"
        v.distancia.text = ""
        v.titulo.text = listOf(c.localidad, c.partido).filter { it.isNotBlank() }.distinct().joinToString(" · ")
        v.detalle.text = buildString {
            if (c.fecha.isNotBlank()) append("Desde: ${c.fecha}\n")
            append("${Analisis.fmt(c.usuarios)} usuarios")
            if (c.normalizacion.isNotBlank()) append(" · Normalización: ${c.normalizacion}")
            if (c.calles.isNotBlank()) append("\nZona: ${c.calles}")
        }
        return v.root
    }

    private fun abrirMapa(focoLat: Double?, focoLon: Double?) {
        if (Estado.reporte == null) return
        startActivity(
            Intent(this, WebActivity::class.java)
                .putExtra(WebActivity.EXTRA_MAPA, true)
                .putExtra(WebActivity.EXTRA_TITULO, "Mapa de cortes")
                .apply {
                    if (focoLat != null && focoLon != null) {
                        putExtra(WebActivity.EXTRA_FOCO_LAT, focoLat)
                        putExtra(WebActivity.EXTRA_FOCO_LON, focoLon)
                    }
                }
        )
    }

    private fun abrirGrafico() =
        WebActivity.abrirUrls(this, "Gráfico de cortes ENRE", Red.GRAFICO, horizontal = true)

    private fun acercaDe() {
        MaterialAlertDialogBuilder(this)
            .setTitle("Cortes ENRE ${BuildConfig.VERSION_NAME}")
            .setMessage(
                "Muestra los cortes de luz de EDENOR y EDESUR cercanos a tu ubicación o a una dirección, " +
                    "con los datos públicos del ENRE (mapa de cortes y tablas por distribuidora).\n\n" +
                    "Se considera falla importante:\n" +
                    "• un alimentador con ${Analisis.fmt(Analisis.UMBRAL_ALIMENTADOR)} usuarios o más sin luz\n" +
                    "• una subestación con ${Analisis.UMBRAL_ALIMENTADORES_SUBESTACION} alimentadores o más fuera de servicio\n" +
                    "• más de ${Analisis.fmt(Analisis.UMBRAL_MASIVO)} usuarios sin luz en una distribuidora\n" +
                    "• una distribuidora que no informa sus cortes\n" +
                    "Se marcan \"cerca tuyo\" las que están a menos de ${Analisis.RADIO_FALLA_CERCANA_KM.toInt()} km.\n\n" +
                    "App no oficial. Compilada el ${BuildConfig.BUILD_DATE}."
            )
            .setPositiveButton("OK", null)
            .show()
    }
}

/** Último reporte, compartido con la pantalla del mapa. */
object Estado {
    var reporte: Reporte? = null
}
