package ar.cortesenre

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.provider.Settings
import android.view.View
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.TextView
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import ar.cortesenre.databinding.ActivityMainBinding
import com.google.android.material.color.MaterialColors
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

class MainActivity : AppCompatActivity() {

    private lateinit var b: ActivityMainBinding
    private val items by lazy { Items(this) }
    private val zonas by lazy { Zonas(assets.open("areas.json").bufferedReader().use { it.readText() }) }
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

        // Pestañas por servicio
        b.tabs.addTab(b.tabs.newTab().setText("Luz").setIcon(R.drawable.ic_bolt))
        b.tabs.addTab(b.tabs.newTab().setText("Agua").setIcon(R.drawable.ic_water))
        b.tabs.addTab(b.tabs.newTab().setText("Gas").setIcon(R.drawable.ic_flame))
        b.tabs.addOnTabSelectedListener(object : com.google.android.material.tabs.TabLayout.OnTabSelectedListener {
            override fun onTabSelected(tab: com.google.android.material.tabs.TabLayout.Tab) {
                prefs.edit().putInt("pestania", tab.position).apply()
                mostrarPestania(tab.position)
            }
            override fun onTabUnselected(tab: com.google.android.material.tabs.TabLayout.Tab) {}
            override fun onTabReselected(tab: com.google.android.material.tabs.TabLayout.Tab) {}
        })
        val pestania = prefs.getInt("pestania", 0).coerceIn(0, 2)
        b.tabs.getTabAt(pestania)?.select()
        mostrarPestania(pestania)
        mostrarZona(null)

        // Agua: consulta de AySA por número de cuenta
        b.cuentaAysa.setText(prefs.getString("cuentaAysa", ""))
        b.consultarAysa.setOnClickListener { consultarAysa() }
        b.cardFallas.setOnClickListener { if (Estado.reporte != null) ListaActivity.abrir(this, ListaActivity.FALLAS) }
        b.cardCercanos.setOnClickListener { if (Estado.reporte != null) ListaActivity.abrir(this, ListaActivity.CERCANOS) }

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
        // La empresa de cada servicio sale de la ubicación; no depende de que responda el ENRE
        mostrarZona(zonas.zona(la, lo))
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

    private fun mostrarPestania(i: Int) {
        b.panelLuz.visibility = if (i == 0) View.VISIBLE else View.GONE
        b.panelAgua.visibility = if (i == 1) View.VISIBLE else View.GONE
        b.panelGas.visibility = if (i == 2) View.VISIBLE else View.GONE
    }

    /** Muestra qué empresa presta cada servicio en la ubicación y sus contactos. Sin ubicación muestra todas. */
    private fun mostrarZona(z: Zona?) {
        val partido = z?.partido?.let { Zonas.nombreLindo(it) }
        val sinUbicacion = "Buscá una dirección o usá tu ubicación para saber qué empresa te corresponde."

        // Luz
        b.contactosLuz.removeAllViews()
        b.contactosLuzZona.text = when {
            z == null -> sinUbicacion
            z.luz != null -> "En esta ubicación${partido?.let { " ($it)" } ?: ""} la luz la distribuye ${z.luz.nombre}."
            else -> "La ubicación está fuera del área de EDENOR y EDESUR."
        }
        if (z?.luz != null) {
            b.contactosLuz.addView(items.prestador(b.contactosLuz, z.luz, "Te corresponde por la dirección consultada", destacada = true))
        } else {
            b.contactosLuz.addView(items.prestador(b.contactosLuz, Contactos.EDENOR))
            b.contactosLuz.addView(items.prestador(b.contactosLuz, Contactos.EDESUR))
        }
        b.contactosLuz.addView(items.prestador(b.contactosLuz, Contactos.ENREGE_LUZ))

        // Agua
        b.contactosAgua.removeAllViews()
        b.contactosAguaZona.text = when {
            z == null -> sinUbicacion
            z.aysa == true -> "AySA presta servicio en $partido (en algunas zonas la red puede no llegar)."
            z.aysa == false -> "AySA no presta servicio en $partido según su área de concesión: el agua la provee el municipio, una cooperativa u otro prestador. Consultá en tu factura."
            else -> "La ubicación está fuera del AMBA; AySA podría no prestar servicio ahí."
        }
        b.contactosAgua.addView(
            items.prestador(b.contactosAgua, Contactos.AYSA, destacada = z?.aysa == true)
        )
        b.contactosAgua.addView(items.prestador(b.contactosAgua, Contactos.ERAS))

        // Gas
        b.contactosGas.removeAllViews()
        b.contactosGasZona.text = when {
            z == null -> sinUbicacion
            z.gas != null -> "En $partido el gas lo distribuye ${z.gas.nombre}."
            partido != null -> "No pudimos confirmar qué empresa distribuye el gas en $partido. Fijate en tu factura."
            else -> "La ubicación está fuera del AMBA."
        }
        if (z?.gas != null) {
            b.contactosGas.addView(items.prestador(b.contactosGas, z.gas, "Te corresponde por la dirección consultada", destacada = true))
        } else {
            b.contactosGas.addView(items.prestador(b.contactosGas, Contactos.METROGAS, "CABA y zona sur"))
            b.contactosGas.addView(items.prestador(b.contactosGas, Contactos.NATURGY, "Zona norte y oeste"))
        }
        b.contactosGas.addView(items.prestador(b.contactosGas, Contactos.ENREGE_GAS))
    }

    private fun consultarAysa() {
        val cuenta = b.cuentaAysa.text?.toString()?.filter { it.isDigit() }.orEmpty()
        prefs.edit().putString("cuentaAysa", cuenta).apply()
        // Se completa el número en la página oficial; la búsqueda (con su verificación anti-robots) la hace el usuario
        val js = "(function(){var c=document.getElementById('cuenta');var f=document.getElementById('formCuentaServ');" +
            "if(c){c.value='$cuenta';c.dispatchEvent(new Event('input'));}" +
            "if(f){f.scrollIntoView({block:'center'});}})()"
        WebActivity.abrirUrls(
            this, "Cortes de agua · AySA",
            listOf("https://www.aysa.com.ar/usuarios/interrupcion_servicio/cortes_de_servicio_de_agua"),
            jsAlCargar = if (cuenta.isNotEmpty()) js else null
        )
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

        // Contadores (al tocarlos se abre el listado)
        val rojo = ContextCompat.getColor(this, R.color.falla)
        val cercanas = r.fallas.count { it.cercana }
        b.numFallas.text = r.fallas.size.toString()
        b.tituloFallas.text = if (r.fallas.size == 1) "Falla importante" else "Fallas importantes"
        b.detalleFallas.text = when {
            cercanas > 0 -> "⚠ $cercanas cerca tuyo (< ${Analisis.RADIO_FALLA_CERCANA_KM.toInt()} km)"
            r.fallas.isEmpty() -> "Sin fallas reportadas"
            else -> "Ninguna cerca tuyo"
        }
        val colorNeutro = MaterialColors.getColor(b.numFallas, com.google.android.material.R.attr.colorOnSurface)
        val colorSecundario = MaterialColors.getColor(b.numFallas, com.google.android.material.R.attr.colorOnSurfaceVariant)
        b.numFallas.setTextColor(if (r.fallas.isNotEmpty()) rojo else colorNeutro)
        b.detalleFallas.setTextColor(if (cercanas > 0) rojo else colorSecundario)

        val km = Analisis.fmtRadio(r.radioKm)
        val usuarios = r.cercanos.sumOf { it.usuariosEnRadio }
        b.numCercanos.text = r.cercanos.size.toString()
        b.tituloCercanos.text = "Cortes a menos de $km km"
        b.detalleCercanos.text = if (r.cercanos.isEmpty()) "✓ Sin cortes en el radio"
        else "${Analisis.fmt(usuarios)} usuarios afectados"
        b.detalleCercanos.setTextColor(colorSecundario)

        // Programados por comunicado y preventivos
        b.listaProgramados.removeAllViews()
        if (r.programadosComunicado.isEmpty()) {
            items.vacio(b.listaProgramados, "No hay cortes programados por comunicado ni preventivos informados.")
        } else {
            r.programadosComunicado.forEach { (e, c) -> b.listaProgramados.addView(items.programado(b.listaProgramados, e, c)) }
        }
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
                    "Agua y gas: AySA, MetroGAS y Naturgy BAN no publican mapas de cortes, así que la app muestra " +
                    "qué empresa te corresponde según la dirección (por partido) y sus contactos de emergencia, " +
                    "y permite consultar en AySA si tu cuenta tiene un corte.\n\n" +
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
