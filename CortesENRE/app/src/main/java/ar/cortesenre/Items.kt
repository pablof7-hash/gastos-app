package ar.cortesenre

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import android.view.LayoutInflater
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.content.ContextCompat
import ar.cortesenre.databinding.ItemCorteBinding
import ar.cortesenre.databinding.ItemPrestadorBinding
import com.google.android.material.button.MaterialButton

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

    /** Tarjeta de una empresa con un botón por contacto: llama o abre WhatsApp. */
    fun prestador(padre: LinearLayout, p: Prestador, nota: String = p.nota, destacada: Boolean = false): View {
        val v = ItemPrestadorBinding.inflate(inflater, padre, false)
        v.nombre.text = p.nombre
        v.nota.text = nota
        if (destacada) {
            v.card.strokeWidth = (2 * a.resources.displayMetrics.density).toInt()
            v.card.strokeColor = com.google.android.material.color.MaterialColors.getColor(
                v.card, com.google.android.material.R.attr.colorPrimary
            )
        }
        p.contactos.forEach { c ->
            val b = inflater.inflate(R.layout.item_boton_contacto, v.contenido, false) as MaterialButton
            b.text = "${c.etiqueta}\n${c.numero}"
            b.setIconResource(if (c.tipo == TipoContacto.WHATSAPP) R.drawable.ic_chat else R.drawable.ic_phone)
            b.contentDescription = (if (c.tipo == TipoContacto.WHATSAPP) "Abrir WhatsApp con " else "Llamar a ") + c.numero
            b.setOnClickListener { if (c.tipo == TipoContacto.WHATSAPP) whatsapp(c.numero) else llamar(c.numero) }
            v.contenido.addView(b)
        }
        return v.root
    }

    /** Abre el marcador con el número cargado (no llama solo, no requiere permisos). */
    fun llamar(numero: String) {
        val digitos = numero.filter { it.isDigit() }
        try {
            a.startActivity(Intent(Intent.ACTION_DIAL, Uri.parse("tel:$digitos")))
        } catch (e: ActivityNotFoundException) {
            Toast.makeText(a, "No hay una app de teléfono para llamar al $numero", Toast.LENGTH_LONG).show()
        }
    }

    /** Abre el chat de WhatsApp con el número (celular argentino: 54 9 + código de área + número). */
    fun whatsapp(numero: String) {
        var d = numero.filter { it.isDigit() }
        if (!d.startsWith("54")) d = "549$d"
        val uri = Uri.parse("https://wa.me/$d")
        for (paquete in listOf("com.whatsapp", "com.whatsapp.w4b", null)) {
            try {
                a.startActivity(Intent(Intent.ACTION_VIEW, uri).apply { if (paquete != null) setPackage(paquete) })
                return
            } catch (_: ActivityNotFoundException) {
            }
        }
        Toast.makeText(a, "No se pudo abrir WhatsApp", Toast.LENGTH_LONG).show()
    }
}
