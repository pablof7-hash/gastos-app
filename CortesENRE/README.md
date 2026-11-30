# Cortes ENRE (Android)

App no oficial que muestra los cortes de luz de EDENOR y EDESUR cerca de tu ubicación (GPS) o de una dirección, con los datos públicos del ENRE.

- Cortes a menos de 1, 2 (por defecto) o 5 km, ordenados por distancia.
- Fallas importantes: alimentadores con ≥1.000 usuarios sin luz, subestaciones con ≥3 alimentadores caídos, cortes masivos (≥50.000) y distribuidoras que no informan.
- Pestañas por servicio (Luz · Agua · Gas): según la dirección muestra qué empresa corresponde (Edenor/Edesur por el área del ENRE; MetroGAS/Naturgy BAN y AySA por partido) con sus teléfonos y WhatsApp de emergencias.
- Agua: consulta oficial de AySA por número de cuenta. AySA, MetroGAS y Naturgy BAN no publican cortes por zona.
- Mapa propio con los cortes y el radio, gráfico oficial de evolución, mapa oficial y tablas del ENRE.

Fuentes: `cortes.enre.gov.ar/mapacortes/datos/Datos_PaginaWeb.js`, `cortes.enre.gov.ar/paginacorte/js/data_EDN.js` / `data_EDS.js`, `cortes.enre.gov.ar/UFS/index.html` (con `www.enre.gov.ar` como respaldo).

Build: `./gradlew assembleDebug`
