> **Este repositorio se reorganizó: cada app tiene ahora su propio repo.**
>
> | App | Repo |
> |---|---|
> | Ticket OCR | https://github.com/pablof7-hash/ticketocr |
> | Servicios (ex Cortes ENRE) | https://github.com/pablof7-hash/servicios |
> | Noticias RSS | https://github.com/pablof7-hash/noticias-rss |
> | Multas por patente | https://github.com/pablof7-hash/multas-patente |
> | Editor IA (archivada) | https://github.com/pablof7-hash/editor-ia |
>
> Este repo queda solo como archivo histórico; las versiones nuevas se publican en los repos de arriba.

# Ticket OCR (gastos-app)

App Android que lee tickets de compra argentinos con la cámara y extrae
**comercio**, **CUIT**, **fecha** y **total en pesos**.

- OCR on-device con Google ML Kit Text Recognition (modelo latino incluido, funciona sin internet).
- Campos editables para corregir lo que el OCR lea mal, forma de pago (configurable) y moneda (ARS/USD).
- Gastos en una base SQLite local, con estado "informado" / "sin informar".
- Generación de CSV en cualquier momento (separado por `;`, abre bien en Excel en español): toma solo
  los gastos sin informar del período elegido y pregunta si marcarlos como informados.
- Reporte de totales por día y forma de pago (últimos 7 o 30 días).
- Interfaz Material 3 con dashboard de inicio, modo oscuro y colores dinámicos (Android 12+).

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

- `MainActivity.kt` — navegación inferior: Inicio, Gastos, Configuración.
- `DashboardFragment.kt` — totalizadores, gráfico de 7 días, gasto por forma de pago, últimos gastos.
- `GastosFragment.kt` / `GastoItem.kt` — lista de gastos con estado (rojo sin informar, verde informado).
- `CameraActivity.kt` — cámara integrada (CameraX), galería y carga a mano.
- `GastoActivity.kt` — formulario de alta/edición con OCR (ML Kit).
- `AjustesFragment.kt` / `ConfigListas.kt` — Configuración: Formas de pago y Monedas.
- `ReportActivity.kt` — tabla de totales por día y forma de pago (7 / 30 días).
- `CsvExport.kt` — generación del CSV de no informados.
- `GastosDb.kt` — base SQLite (gastos, formas de pago, monedas); migra los datos de versiones anteriores.
- `TicketParser.kt`, `Reportes.kt` — lógica pura con tests.
