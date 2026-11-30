package ar.cortesenre

import android.app.Activity
import android.content.Intent
import android.view.LayoutInflater
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.content.ContextCompat
import ar.cortesenre.databinding.ItemCorteBinding

/** Arma las tarjetas de cortes y fallas; la usan la pantalla principal y la de listado. */
class Items(private val a: Activity) {

    private val inflater = LayoutInflater.from(a)

    fun vacio(contenedor: LinearLayout, texto: String) {
        val tv = inflater.inflate(R.layout.item_vacio, contenedor, false) as TextView
        tv.text = texto
        contenedor.addView(tv)
    }

    fun colorEmpresa(e: Empresa?) = ContextCompat.getColor(
        a, when (e) {
            Empresa.EDENOR -> R.color.edenor
            Empresa.EDESUR -> R.color.edesur
            null -> R.color.falla
        }
    )

    fun cercano(padre: LinearLayout, g: GrupoCercano): View {
        val v = ItemCorteBinding.inflate(inflater, padre, false)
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

    fun falla(padre: LinearLayout, f: FallaImportante): View {
        val v = ItemCorteBinding.inflate(inflater, padre, false)
        val rojo = ContextCompat.getColor(a, R.color.falla)
        v.card.setCardBackgroundColor(ContextCompat.getColor(a, R.color.falla_fondo))
        v.card.strokeColor = rojo
        v.barra.setBackgroundColor(rojo)
        v.etiqueta.setTextColor(rojo)
        v.etiqueta.text = "⚠ ${f.empresa?.nombre ?: ""}" + if (f.cercana) " · CERCA TUYO" else ""
        v.distancia.text = f.distanciaKm?.let { "a ${Analisis.fmtKm(it)}" } ?: ""
        v.distancia.setTextColor(rojo)
        val texto = ContextCompat.getColor(a, R.color.falla_texto)
        v.titulo.text = f.titulo
        v.titulo.setTextColor(texto)
        v.detalle.text = f.detalle
        v.detalle.setTextColor(texto)
        if (f.lat != null && f.lon != null) v.card.setOnClickListener { abrirMapa(f.lat, f.lon) }
        return v.root
    }

    fun programado(padre: LinearLayout, e: Empresa, c: CorteTabla): View {
        val v = ItemCorteBinding.inflate(inflater, padre, false)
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

    /** Tocar un corte o una falla lo muestra en el mapa. */
    private fun abrirMapa(lat: Double, lon: Double) {
        if (Estado.reporte == null) return
        a.startActivity(
            Intent(a, WebActivity::class.java)
                .putExtra(WebActivity.EXTRA_MAPA, true)
                .putExtra(WebActivity.EXTRA_TITULO, "Mapa de cortes")
                .putExtra(WebActivity.EXTRA_FOCO_LAT, lat)
                .putExtra(WebActivity.EXTRA_FOCO_LON, lon)
        )
    }
}
