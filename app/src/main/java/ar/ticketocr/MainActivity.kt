package ar.ticketocr

import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.appcompat.app.AppCompatActivity
import androidx.fragment.app.Fragment
import ar.ticketocr.databinding.ActivityMainBinding

/** Contenedor con navegación inferior: Inicio (dashboard), Gastos y Configuración. */
class MainActivity : AppCompatActivity() {

    private lateinit var b: ActivityMainBinding

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        b = ActivityMainBinding.inflate(layoutInflater)
        setContentView(b.root)
        GastosDb.get(this)  // abre la base y migra datos viejos si hace falta

        b.bottomNav.setOnItemSelectedListener { mostrar(it.itemId); true }
        if (savedInstanceState == null) {
            b.bottomNav.selectedItemId = R.id.nav_inicio
        }
    }

    fun irA(itemId: Int) {
        b.bottomNav.selectedItemId = itemId
    }

    /** Fragmentos con show/hide para conservar scroll y filtros al cambiar de pestaña. */
    private fun mostrar(itemId: Int) {
        val tag = itemId.toString()
        val fm = supportFragmentManager
        val tx = fm.beginTransaction()
        fm.fragments.forEach { if (it.tag != tag) tx.hide(it) }
        val existente = fm.findFragmentByTag(tag)
        if (existente != null) {
            tx.show(existente)
        } else {
            val f: Fragment = when (itemId) {
                R.id.nav_gastos -> GastosFragment()
                R.id.nav_ajustes -> AjustesFragment()
                else -> DashboardFragment()
            }
            tx.add(R.id.contenedor, f, tag)
        }
        tx.setReorderingAllowed(true).commit()
    }

    companion object {
        fun escanear(ctx: Context) = ctx.startActivity(Intent(ctx, CameraActivity::class.java))
        fun abrirGasto(ctx: Context, id: Long) =
            ctx.startActivity(Intent(ctx, GastoActivity::class.java).putExtra(GastoActivity.EXTRA_ID, id))
    }
}

/** Fragmento que se refresca al volver a mostrarse (onResume o al cambiar de pestaña). */
abstract class FragmentoRefrescable : Fragment() {
    abstract fun refrescar()
    override fun onResume() { super.onResume(); if (!isHidden) refrescar() }
    override fun onHiddenChanged(hidden: Boolean) { super.onHiddenChanged(hidden); if (!hidden) refrescar() }
}
