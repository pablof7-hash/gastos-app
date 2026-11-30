package ar.cortesenre

import android.os.Bundle
import android.view.View
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import ar.cortesenre.databinding.ActivityMainBinding
import com.google.android.material.color.MaterialColors
import com.google.android.material.snackbar.Snackbar
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.withContext
import kotlinx.coroutines.launch

/** Servicios (luz, agua y gas) de la ubicación elegida en la pantalla de inicio. */
class MainActivity : AppCompatActivity() {

    companion object {
        const val EXTRA_LAT = "lat"
        const val EXTRA_LON = "lon"
        const val EXTRA_LUGAR = "lugar"
    }

    private lateinit var b: ActivityMainBinding
    private val items by lazy { Items(this) }
    private val zonas get() = Estado.zonas(this)
    private val prefs by lazy { getSharedPreferences("cortes", MODE_PRIVATE) }

    private var lat: Double? = null
    private var lon: Double? = null
    // Se guardan fuera de la pantalla para no descargar todo de nuevo al girar el teléfono
    private var datos: Red.Datos?
        get() = Estado.datos
        set(v) { Estado.datos = v }
    private var datosHora: Long
        get() = Estado.datosHora
        set(v) { Estado.datosHora = v }
    private var trabajo: Job? = null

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
                R.id.acerca -> Dialogos.acercaDe(this)
            }
            true
        }

        b.toolbar.setNavigationOnClickListener { finish() }

        // Preferencias guardadas
        b.radios.check(
            when (prefs.getFloat("radio", 2f)) {
                1f -> R.id.r1
                5f -> R.id.r5
                else -> R.id.r2
            }
        )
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

        // Ubicación elegida en la pantalla de inicio
        val la = intent.getDoubleExtra(EXTRA_LAT, Double.NaN)
        val lo = intent.getDoubleExtra(EXTRA_LON, Double.NaN)
        if (la.isNaN() || lo.isNaN()) { finish(); return }
        mostrarLugar(intent.getStringExtra(EXTRA_LUGAR).orEmpty())
        // Única descarga automática: al llegar desde la búsqueda de la dirección.
        // Si la pantalla se recrea (por ejemplo al girar el teléfono) se reutilizan los datos ya descargados.
        // Después, los datos solo se actualizan con el botón Actualizar o deslizando hacia abajo.
        if (savedInstanceState == null || datos == null) {
            Estado.reporte = null  // no mostrar datos de una dirección anterior
            consultar(la, lo, forzar = true)
        } else {
            consultar(la, lo, forzar = false)
        }
    }


    /** Botón "Actualizar" y deslizar hacia abajo: siempre vuelve a descargar los datos del ENRE. */
    private fun refrescar() {
        val la = lat; val lo = lon
        if (la == null || lo == null) { b.swipe.isRefreshing = false; return }
        b.swipe.isRefreshing = true
        consultar(la, lo, forzar = true, manual = true)
    }

    private fun consultar(la: Double, lo: Double, forzar: Boolean, manual: Boolean = false) {
        trabajo?.cancel()
        trabajo = lifecycleScope.launch { consultarAhora(la, lo, forzar, manual) }
    }

    /**
     * forzar = descargar de nuevo; si no, reutiliza lo descargado (por ejemplo al cambiar el radio).
     * manual = lo pidió el usuario: se avisa el resultado aunque el ENRE no haya publicado datos nuevos.
     */
    private suspend fun consultarAhora(la: Double, lo: Double, forzar: Boolean, manual: Boolean = false) {
        lat = la; lon = lo
        // La empresa de cada servicio sale de la ubicación; no depende de que responda el ENRE
        mostrarZona(withContext(Dispatchers.Default) { zonas.zona(la, lo) })
        try {
            var d = datos
            val horaAnterior = d?.let { horaEnre(it) }
            if (d == null || forzar) {
                cargando(true, "Consultando cortes del ENRE…")
                d = Red.descargar()
                datos = d
                datosHora = System.currentTimeMillis()
                if (manual) {
                    val nueva = horaEnre(d)
                    val msg = when {
                        nueva == null -> "Datos actualizados"
                        horaAnterior == null || nueva != horaAnterior -> "Datos actualizados: el ENRE publicó a las $nueva hs"
                        else -> "Sin novedades: el ENRE todavía no publicó datos nuevos (lo hace cada 5 minutos aprox.). Último: $nueva hs"
                    }
                    Snackbar.make(b.root, msg, Snackbar.LENGTH_LONG).show()
                }
            }
            val radio = radioKm
            val r = withContext(Dispatchers.Default) { Analisis.analizar(la, lo, radio, d.mapa, d.tablas, d.mapa.obtenido) }
            Estado.reporte = r
            cargando(false)
            mostrar(r)
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            cargando(false)
            if (manual) Snackbar.make(b.root, "No se pudo actualizar. Revisá la conexión.", Snackbar.LENGTH_LONG).show()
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
        val sinUbicacion = "No se pudo determinar la ubicación."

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
        val consultado = java.text.SimpleDateFormat("HH:mm:ss", java.util.Locale("es", "AR")).format(java.util.Date(datosHora))
        b.actualizado.text = when {
            hora != null -> "Datos publicados por el ENRE a las $hora hs · consultados a las $consultado"
            r.obtenido.isNotBlank() -> "Datos del ENRE: ${r.obtenido} · consultados a las $consultado"
            else -> "Consultados a las $consultado"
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

    /** Hora en que el ENRE publicó los datos (la de las tablas, o la del mapa si faltan). */
    private fun horaEnre(d: Red.Datos): String? =
        d.tablas.values.map { it.ultimaActualizacion }.firstOrNull { it.isNotBlank() }
            ?: Regex("""(\d{1,2}:\d{2})""").find(d.mapa.obtenido)?.value

    private fun abrirGrafico() =
        WebActivity.abrirUrls(this, "Gráfico de cortes ENRE", Red.GRAFICO, horizontal = true)
}

/** Último reporte, compartido con la pantalla del mapa. */
object Estado {
    var reporte: Reporte? = null
    var datos: Red.Datos? = null
    var datosHora = 0L

    private var zonas: Zonas? = null

    /** Las áreas de concesión se leen una sola vez por ejecución de la app. */
    fun zonas(ctx: android.content.Context): Zonas =
        zonas ?: Zonas(ctx.assets.open("areas.json").bufferedReader().use { it.readText() }).also { zonas = it }
}
