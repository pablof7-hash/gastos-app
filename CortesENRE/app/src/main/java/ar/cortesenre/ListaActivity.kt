package ar.cortesenre

import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.appcompat.app.AppCompatActivity
import ar.cortesenre.databinding.ActivityListaBinding

/** Listado de fallas importantes o de cortes cercanos del último reporte. */
class ListaActivity : AppCompatActivity() {

    companion object {
        private const val EXTRA_TIPO = "tipo"
        const val FALLAS = "fallas"
        const val CERCANOS = "cercanos"

        fun abrir(ctx: Context, tipo: String) =
            ctx.startActivity(Intent(ctx, ListaActivity::class.java).putExtra(EXTRA_TIPO, tipo))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val b = ActivityListaBinding.inflate(layoutInflater)
        setContentView(b.root)
        b.toolbar.setNavigationIcon(R.drawable.ic_arrow_back)
        b.toolbar.setNavigationOnClickListener { finish() }

        // Si el sistema cerró la app y se perdió el reporte, se vuelve a la pantalla principal
        val r = Estado.reporte ?: run { finish(); return }
        val items = Items(this)
        val km = Analisis.fmtRadio(r.radioKm)

        if (intent.getStringExtra(EXTRA_TIPO) == FALLAS) {
            b.toolbar.title = "Fallas importantes"
            val cerca = r.fallas.count { it.cercana }
            b.toolbar.subtitle = "${r.fallas.size} en total" + if (cerca > 0) " · $cerca cerca tuyo" else ""
            if (r.fallas.isEmpty()) items.vacio(b.lista, "No hay fallas importantes reportadas en este momento.")
            else r.fallas.forEach { b.lista.addView(items.falla(b.lista, it)) }
        } else {
            b.toolbar.title = "Cortes a menos de $km km"
            b.toolbar.subtitle = "${r.cercanos.size} cortes · ${Analisis.fmt(r.cercanos.sumOf { it.usuariosEnRadio })} usuarios"
            if (r.cercanos.isEmpty()) items.vacio(b.lista, "✓ No hay cortes reportados a menos de $km km de esta ubicación.")
            else r.cercanos.forEach { b.lista.addView(items.cercano(b.lista, it)) }
        }
        b.pie.text = "Tocá un corte para verlo en el mapa."
    }
}
