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
    private var zona: Zona? = null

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
                R.id.medir -> Diagnostico.medir(this)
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

        // Navegación inferior Luz · Agua · Gas
        b.bottomNav.setOnItemSelectedListener { item ->
            val i = when (item.itemId) { R.id.navAgua -> 1; R.id.navGas -> 2; else -> 0 }
            prefs.edit().putInt("pestania", i).apply()
            mostrarPestania(i)
            true
        }
        val pestania = prefs.getInt("pestania", 0).coerceIn(0, 2)
        b.bottomNav.selectedItemId = listOf(R.id.navLuz, R.id.navAgua, R.id.navGas)[pestania]
        mostrarPestania(pestania)
        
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
    /**
     * Al salir de la pantalla se cancela una descarga en curso: los datos solo se piden con la app a la vista.
     * Lo ya descargado se conserva; para traer datos nuevos se usa Actualizar.
     */
    override fun onStop() {
        super.onStop()
        if (trabajo?.isActive == true) {
            trabajo?.cancel()
            cargando(false)
            mostrarEstado("La consulta se interrumpió al salir de la app. Deslizá hacia abajo para actualizar.", error = false)
        }
    }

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
            items.hero(b.heroLuz, Estilo.LUZ, zona?.luz?.let { "Te corresponde ${it.nombre}" } ?: "Luz",
                "No se pudieron descargar los cortes del ENRE. Deslizá hacia abajo para reintentar.")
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
        b.toolbar.title = listOf("Luz", "Agua", "Gas")[i]
        // El indicador de la pestaña activa toma el color de su servicio
        val indicador = listOf(R.color.luz_indicador, R.color.agua_indicador, R.color.gas_indicador)[i]
        b.bottomNav.itemActiveIndicatorColor = android.content.res.ColorStateList.valueOf(ContextCompat.getColor(this, indicador))
    }

    /** Qué empresa presta cada servicio en la ubicación: tarjetas de resumen y contactos. */
    private fun mostrarZona(z: Zona?) {
        zona = z
        val partido = z?.partido?.let { Zonas.nombreLindo(it) }

        // Luz: el resumen definitivo llega con los datos del ENRE (mostrarHeroLuz)
        mostrarHeroLuz(null)
        b.contactosLuz.removeAllViews()
        if (z?.luz != null) {
            b.contactosLuz.addView(items.prestador(b.contactosLuz, z.luz, "", Estilo.LUZ_OK))
        } else {
            b.contactosLuz.addView(items.prestador(b.contactosLuz, Contactos.EDENOR))
            b.contactosLuz.addView(items.prestador(b.contactosLuz, Contactos.EDESUR))
        }
        b.contactosLuz.addView(items.prestador(b.contactosLuz, Contactos.ENREGE_LUZ))

        // Agua
        when (z?.aysa) {
            true -> items.hero(b.heroAgua, Estilo.AGUA, "Te corresponde AySA", "AySA presta servicio en $partido")
            false -> items.hero(b.heroAgua, Estilo.AGUA, "AySA no presta servicio acá",
                "En $partido el agua la provee el municipio, una cooperativa u otro prestador. Fijate en tu factura.")
            null -> items.hero(b.heroAgua, Estilo.AGUA, "Fuera del área de AySA", "La ubicación está fuera del AMBA.")
        }
        b.contactosAgua.removeAllViews()
        b.contactosAgua.addView(items.prestador(b.contactosAgua, Contactos.AYSA, "", if (z?.aysa == true) Estilo.AGUA else null))
        b.contactosAgua.addView(items.prestador(b.contactosAgua, Contactos.ERAS))

        // Gas
        val gas = z?.gas
        when {
            gas != null -> items.hero(b.heroGas, Estilo.GAS, "Te corresponde ${gas.nombre}",
                if (gas === Contactos.METROGAS) "CABA y zona sur del AMBA · $partido" else "Zona norte y oeste del AMBA · $partido")
            partido != null -> items.hero(b.heroGas, Estilo.GAS, "Distribuidora sin confirmar",
                "No pudimos confirmar quién distribuye el gas en $partido. Fijate en tu factura.")
            else -> items.hero(b.heroGas, Estilo.GAS, "Fuera del AMBA", "La ubicación está fuera del área de MetroGAS y Naturgy BAN.")
        }
        val emergencia = gas?.contactos?.firstOrNull { it.tipo == TipoContacto.TELEFONO }
        b.emergenciaGas.visibility = if (emergencia != null) View.VISIBLE else View.GONE
        if (emergencia != null) {
            b.emergenciaGas.text = "Emergencias ${emergencia.numero}"
            b.emergenciaGas.setOnClickListener { items.llamar(emergencia.numero) }
        }
        b.contactosGas.removeAllViews()
        if (gas != null) {
            b.contactosGas.addView(items.prestador(b.contactosGas, gas, "", Estilo.GAS))
        } else {
            b.contactosGas.addView(items.prestador(b.contactosGas, Contactos.METROGAS, "CABA y zona sur"))
            b.contactosGas.addView(items.prestador(b.contactosGas, Contactos.NATURGY, "Zona norte y oeste"))
        }
        b.contactosGas.addView(items.prestador(b.contactosGas, Contactos.ENREGE_GAS))
    }

    /** Resumen de la luz: rojo si hay cortes o fallas cerca, verde si no; mientras carga, el color de la luz. */
    private fun mostrarHeroLuz(r: Reporte?) {
        val luz = zona?.luz
        val empresa = luz?.let { "Te corresponde ${it.nombre}" } ?: "Fuera del área de EDENOR y EDESUR"
        if (r == null) {
            items.hero(b.heroLuz, Estilo.LUZ, luz?.let { "Te corresponde ${it.nombre}" } ?: "Luz", "Consultando los cortes del ENRE…")
            return
        }
        val km = Analisis.fmtRadio(r.radioKm)
        val fallasCerca = r.fallas.count { it.cercana }
        val partes = mutableListOf(empresa)
        if (r.cercanos.isNotEmpty()) partes += "${r.cercanos.size} ${if (r.cercanos.size == 1) "corte" else "cortes"} a menos de $km km"
        if (fallasCerca > 0) {
            val d = r.fallas.filter { it.cercana }.mapNotNull { it.distanciaKm }.minOrNull()
            partes += "$fallasCerca ${if (fallasCerca == 1) "falla importante" else "fallas importantes"}" + (d?.let { " a ${Analisis.fmtKm(it)}" } ?: "")
        }
        if (r.cercanos.isEmpty() && fallasCerca == 0) {
            items.hero(b.heroLuz, Estilo.LUZ_OK, "Sin cortes cerca tuyo", "$empresa · ningún corte a menos de $km km")
        } else {
            items.hero(b.heroLuz, Estilo.LUZ_CORTES, "Hay cortes cerca tuyo", partes.joinToString(" · "))
        }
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
        val pin = ContextCompat.getDrawable(this, R.drawable.ic_place)?.mutate()?.apply {
            val t = (16 * resources.displayMetrics.density).toInt()
            setBounds(0, 0, t, t)
            setTint(ContextCompat.getColor(this@MainActivity, R.color.texto3))
        }
        b.lugar.setCompoundDrawablesRelative(pin, null, null, null)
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
                t?.ayer?.let { append(" · ayer ${Analisis.fmt(it)}") }
            }
        }
        total(Empresa.EDENOR, b.totalEdenor, b.detalleEdenor)
        total(Empresa.EDESUR, b.totalEdesur, b.detalleEdesur)
        val dos = (2 * resources.displayMetrics.density).toInt()
        val mia = zona?.luz
        b.cardEdenor.strokeWidth = if (mia === Contactos.EDENOR) dos else 0
        b.cardEdenor.strokeColor = ContextCompat.getColor(this, R.color.edenor)
        b.etiquetaEdenor.text = if (mia === Contactos.EDENOR) "EDENOR · tu zona" else "EDENOR"
        b.cardEdesur.strokeWidth = if (mia === Contactos.EDESUR) dos else 0
        b.cardEdesur.strokeColor = ContextCompat.getColor(this, R.color.edesur)
        b.etiquetaEdesur.text = if (mia === Contactos.EDESUR) "EDESUR · tu zona" else "EDESUR"
        mostrarHeroLuz(r)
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
        b.seccionProgramados.visibility = if (r.programadosComunicado.isEmpty()) View.GONE else View.VISIBLE
        r.programadosComunicado.forEach { (e, c) -> b.listaProgramados.addView(items.programado(b.listaProgramados, e, c)) }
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
