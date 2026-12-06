package ar.noticiasrss

import android.view.View
import android.view.ViewGroup
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h914dp-xxhdpi")
@org.robolectric.annotation.ConscryptMode(org.robolectric.annotation.ConscryptMode.Mode.OFF)
class MapaTamanosTest {
    private fun find(v: View, out: MutableList<MapaLayout>) { if (v is MapaLayout) out.add(v); if (v is ViewGroup) for (i in 0 until v.childCount) find(v.getChildAt(i), out) }

    /** Las etiquetas del mapa deben ser chicas y quedar dentro del mapa. */
    @Test fun etiquetasDelMapa() {
        val a = Robolectric.buildActivity(MapaActivity::class.java).setup().visible().get()
        val v = a.window.decorView
        v.measure(View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(2200, View.MeasureSpec.EXACTLY))
        v.layout(0, 0, 1080, 2200)
        val l = ArrayList<MapaLayout>(); find(v, l)
        val m = l[0]
        for (i in 0 until m.childCount) {
            val c = m.getChildAt(i)
            assertTrue("chip $i ancho ${c.width}", c.width in 60..(m.width / 2))
            assertTrue("chip $i dentro", c.left >= 0 && c.right <= m.width && c.top >= 0 && c.bottom <= m.height)
            for (j in i + 1 until m.childCount) {
                val d = m.getChildAt(j)
                assertTrue("chips $i y $j superpuestos", c.right <= d.left || d.right <= c.left || c.bottom <= d.top || d.bottom <= c.top)
            }
        }
    }
}
