package ar.cortesenre

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Intent
import android.content.res.ColorStateList
import android.net.Uri
import android.view.LayoutInflater
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.annotation.ColorRes
import androidx.annotation.DrawableRes
import androidx.core.content.ContextCompat
import ar.cortesenre.databinding.ItemBotonContactoBinding
import ar.cortesenre.databinding.ItemCorteBinding
import ar.cortesenre.databinding.ItemPrestadorBinding
import ar.cortesenre.databinding.ViewHeroBinding

/** Colores de cada servicio (y de los estados de la luz) según la maqueta. */
enum class Estilo(
    @ColorRes val fondo: Int,
    @ColorRes val badge: Int,
    @ColorRes val titulo: Int,
    @ColorRes val texto: Int,
    @DrawableRes val icono: Int
) {
    LUZ(R.color.luz_fondo, R.color.luz_icono, R.color.luz_icono, R.color.luz_icono, R.drawable.ic_bolt),
    LUZ_CORTES(R.color.falla_fondo, R.color.falla, R.color.falla_texto, R.color.falla_texto2, R.drawable.ic_bolt),
    LUZ_OK(R.color.ok_fondo, R.color.ok_badge, R.color.ok_titulo, R.color.ok_texto, R.drawable.ic_bolt),
    AGUA(R.color.agua_fondo, R.color.agua_badge, R.color.agua_titulo, R.color.agua_texto, R.drawable.ic_water),
    GAS(R.color.gas_fondo, R.color.gas_badge, R.color.gas_titulo, R.color.gas_texto, R.drawable.ic_flame)
}

/** Arma las tarjetas de cortes, fallas y contactos; la usan la pantalla de servicios y la de listado. */
class Items(private val a: Activity) {

    private val inflater = LayoutInflater.from(a)
    private fun color(@ColorRes id: Int) = ContextCompat.getColor(a, id)

    /** Tarjeta de resumen de arriba de cada servicio. */
    fun hero(h: ViewHeroBinding, estilo: Estilo, titulo: String, detalle: String) {
        h.card.setCardBackgroundColor(color(estilo.fondo))
        h.badge.backgroundTintList = ColorStateList.valueOf(color(estilo.badge))
        h.icono.setImageResource(estilo.icono)
        h.titulo.text = titulo
        h.titulo.setTextColor(color(estilo.titulo))
        h.detalle.text = detalle
        h.detalle.setTextColor(color(estilo.texto))
    }

    fun vacio(contenedor: LinearLayout, texto: String) {
        val tv = inflater.inflate(R.layout.item_vacio, contenedor, false) as TextView
        tv.text = texto
        contenedor.addView(tv)
    }

    fun colorEmpresa(e: Empresa?) = color(
        when (e) {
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
        val rojo = color(R.color.falla)
        v.card.setCardBackgroundColor(color(R.color.falla_fondo))
        v.barra.setBackgroundColor(rojo)
        v.etiqueta.setTextColor(rojo)
        v.etiqueta.text = "${f.empresa?.nombre ?: ""}" + if (f.cercana) " · CERCA TUYO" else ""
        v.distancia.text = f.distanciaKm?.let { "a ${Analisis.fmtKm(it)}" } ?: ""
        v.distancia.setTextColor(rojo)
        v.titulo.text = f.titulo
        v.titulo.setTextColor(color(R.color.falla_texto))
        v.detalle.text = f.detalle
        v.detalle.setTextColor(color(R.color.falla_texto2))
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
        v.card.isClickable = false
        return v.root
    }

    /**
     * Tarjeta de una empresa con un botón por contacto: llama o abre WhatsApp.
     * Con [estilo], la tarjeta lleva la insignia "Te corresponde" en el color del servicio.
     */
    fun prestador(padre: LinearLayout, p: Prestador, nota: String = p.nota, estilo: Estilo? = null): View {
        val v = ItemPrestadorBinding.inflate(inflater, padre, false)
        v.nombre.text = p.nombre
        v.nota.text = nota
        v.nota.visibility = if (nota.isBlank()) View.GONE else View.VISIBLE
        if (estilo != null) {
            v.insignia.visibility = View.VISIBLE
            v.insignia.backgroundTintList = ColorStateList.valueOf(color(estilo.fondo))
            v.insignia.setTextColor(color(estilo.titulo))
        }
        p.contactos.forEach { c ->
            val bt = ItemBotonContactoBinding.inflate(inflater, v.contenido, false)
            val wa = c.tipo == TipoContacto.WHATSAPP
            bt.card.setCardBackgroundColor(color(if (wa) R.color.wa_fondo else R.color.tel_fondo))
            bt.icono.setImageResource(if (wa) R.drawable.ic_chat else R.drawable.ic_phone)
            bt.icono.imageTintList = ColorStateList.valueOf(color(if (wa) R.color.wa_icono else R.color.primario))
            bt.etiqueta.text = if (wa) "${c.etiqueta} · abre el chat" else c.etiqueta
            bt.numero.text = c.numero
            bt.card.contentDescription = (if (wa) "Abrir WhatsApp con " else "Llamar a ") + c.numero
            bt.card.setOnClickListener { if (wa) whatsapp(c.numero) else llamar(c.numero) }
            v.contenido.addView(bt.root)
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
