package ar.ticketocr

import android.content.Intent
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import ar.ticketocr.databinding.FragmentAjustesBinding

class AjustesFragment : FragmentoRefrescable() {

    private var _b: FragmentAjustesBinding? = null
    private val b get() = _b!!

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, s: Bundle?): View {
        _b = FragmentAjustesBinding.inflate(inflater, container, false)
        return b.root
    }

    override fun onViewCreated(view: View, s: Bundle?) {
        b.itemFormas.icono.setImageResource(R.drawable.ic_credit_card)
        b.itemFormas.titulo.text = "Formas de pago"
        b.itemFormas.root.setOnClickListener { startActivity(Intent(requireContext(), FormasPagoActivity::class.java)) }

        b.itemMonedas.icono.setImageResource(R.drawable.ic_money)
        b.itemMonedas.titulo.text = "Monedas"
        b.itemMonedas.root.setOnClickListener { startActivity(Intent(requireContext(), MonedasActivity::class.java)) }

        b.itemVersion.icono.setImageResource(R.drawable.ic_info)
        b.itemVersion.titulo.text = "Ticket OCR"
        b.itemVersion.subtitulo.text =
            "Versión ${BuildConfig.VERSION_NAME}\nDesarrollada por Pablo Fernandez\nÚltimo build: ${BuildConfig.BUILD_DATE}"
        b.itemVersion.accion.visibility = View.GONE
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _b = null
    }

    override fun refrescar() {
        val b = _b ?: return
        val db = GastosDb.get(requireContext())
        val formas = db.formasPago()
        b.itemFormas.subtitulo.text = formas.joinToString(", ")
        b.itemMonedas.subtitulo.text = db.monedas().joinToString(", ") { it.codigo } + " · ARS por defecto"
    }
}
