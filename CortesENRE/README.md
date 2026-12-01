# Servicios (Android) — antes "Cortes ENRE"

App no oficial con el estado de la luz, el agua y el gas en el AMBA. Primero se ingresa una dirección (o se usa el GPS) y después se navega entre Luz, Agua y Gas. Los cortes de luz de EDENOR y EDESUR salen de los datos públicos del ENRE.

- Cortes a menos de 1, 2 (por defecto) o 5 km, ordenados por distancia.
- Fallas importantes: alimentadores con ≥1.000 usuarios sin luz, subestaciones con ≥3 alimentadores caídos, cortes masivos (≥50.000) y distribuidoras que no informan.
- Pestañas por servicio (Luz · Agua · Gas): según la dirección muestra qué empresa corresponde (Edenor/Edesur por el área del ENRE; MetroGAS/Naturgy BAN y AySA por partido) con sus teléfonos y WhatsApp de emergencias.
- Agua: consulta oficial de AySA por número de cuenta. AySA, MetroGAS y Naturgy BAN no publican cortes por zona.
- Mapa propio con los cortes y el radio, gráfico oficial de evolución, mapa oficial y tablas del ENRE.

Fuentes: `cortes.enre.gov.ar/mapacortes/datos/Datos_PaginaWeb.js`, `cortes.enre.gov.ar/paginacorte/js/data_EDN.js` / `data_EDS.js`, `cortes.enre.gov.ar/UFS/index.html` (con `www.enre.gov.ar` como respaldo).

Interfaz (v2.0): pantalla de inicio con dirección o GPS y consultas recientes; pantalla de servicios con barra inferior Luz · Agua · Gas, una tarjeta de resumen por servicio y botones grandes de llamada y WhatsApp.

Build (versión publicada, optimizada con R8, ~1,6 MB): `./gradlew assembleRelease`
