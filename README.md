# Ticket OCR (gastos-app)

App Android que lee tickets de compra argentinos con la cámara y extrae
**comercio**, **CUIT**, **fecha** y **total en pesos**.

- OCR on-device con Google ML Kit Text Recognition (modelo latino incluido, funciona sin internet).
- Campos editables para corregir lo que el OCR lea mal.
- Historial local, suma total y exportación a CSV (separado por `;`, abre bien en Excel en español).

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
- `MainActivity.kt` — cámara/galería, OCR, formulario e historial.
- `TicketStore.kt` — persistencia en SharedPreferences.
