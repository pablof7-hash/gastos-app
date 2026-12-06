package ar.noticiasrss

import android.content.Intent
import android.view.View
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
@org.robolectric.annotation.ConscryptMode(org.robolectric.annotation.ConscryptMode.Mode.OFF)
class ArranqueTest {
    private fun medir(a: android.app.Activity) {
        val v = a.window.decorView
        v.measure(View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(2200, View.MeasureSpec.EXACTLY))
        v.layout(0, 0, 1080, 2200)
        val b = android.graphics.Bitmap.createBitmap(1080, 2200, android.graphics.Bitmap.Config.ARGB_8888)
        v.draw(android.graphics.Canvas(b))
    }

    @Test fun mapa() { medir(Robolectric.buildActivity(MapaActivity::class.java).setup().get()) }

    @Test fun pais() {
        for (p in Catalogo.paises) {
            val i = Intent(RuntimeEnvironment.getApplication(), PaisActivity::class.java).putExtra("pais", p.code)
            medir(Robolectric.buildActivity(PaisActivity::class.java, i).setup().get())
        }
    }

    @Test fun medio() {
        val i = Intent(RuntimeEnvironment.getApplication(), MedioActivity::class.java).putExtra("medio", "clarin")
        medir(Robolectric.buildActivity(MedioActivity::class.java, i).setup().get())
    }

    @Test fun nota() {
        val i = Intent(RuntimeEnvironment.getApplication(), NotaActivity::class.java).putExtra("medio", "clarin")
            .putExtra("titulo", "Titulo").putExtra("link", "https://a.com").putExtra("resumen", "<p>Hola</p>").putExtra("contenido", "").putExtra("fecha", 1L)
        medir(Robolectric.buildActivity(NotaActivity::class.java, i).setup().get())
    }
}
