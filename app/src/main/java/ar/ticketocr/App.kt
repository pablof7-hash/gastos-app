package ar.ticketocr

import android.app.Application
import com.google.android.material.color.DynamicColors

class App : Application() {
    override fun onCreate() {
        super.onCreate()
        // Material You: en Android 12+ toma los colores del fondo de pantalla
        DynamicColors.applyToActivitiesIfAvailable(this)
    }
}
