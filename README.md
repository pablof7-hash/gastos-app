# Ticket OCR (gastos-app)

App Android que lee tickets de compra argentinos con la cámara y extrae
**comercio**, **CUIT**, **fecha** y **total en pesos**.

- OCR on-device con Google ML Kit Text Recognition (modelo latino incluido, funciona sin internet).
- Campos editables para corregir lo que el OCR lea mal, forma de pago (configurable) y moneda (ARS/USD).
- Gastos en una base SQLite local, con estado "informado" / "sin informar".
- Generación de CSV en cualquier momento (separado por `;`, abre bien en Excel en español): toma solo
  los gastos sin informar del período elegido y pregunta si marcarlos como informados.
- Reporte de totales por día y forma de pago (últimos 7 o 30 días).

## Compilar

```bash
./gradlew assembleDebug      # APK en app/build/outputs/apk/debug/
./gradlew testDebugUnitTest  # tests del parser
```

Requiere JDK 17+ y Android SDK (platform 34). Para compilar en un dispositivo ARM64
(Termux/PRoot), hay que apuntar `android.aapt2FromMavenOverride` en
`~/.gradle/gradle.properties` a un `aapt2` que funcione en ARM64 (por ejemplo, el
oficial ejecutado con `qemu-x86_64`).

## Estructura

- `TicketParser.kt` — heurísticas de extracción (Kotlin puro, con tests).
- `MainActivity.kt` — cámara/galería, OCR, formulario, historial y exportación.
- `GastosDb.kt` — base SQLite (gastos y formas de pago); migra los datos de la v0.2.
- `Reportes.kt` — períodos, CSV y tabla de totales (Kotlin puro, con tests).
- `ReportActivity.kt` / `SettingsActivity.kt` — reporte de totales y configuración.
