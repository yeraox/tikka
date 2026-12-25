# Referencias por tipo de recinto

Capturas de la interfaz con estadio, pabellón, sala, festival y arena circular (las de `../mobile` y `../desktop` son sobre todo de teatro). Generadas con Playwright desde `venues.html` (HTML estático, mismos tokens Telón y portadas de `../covers`). Son referencia visual, no especificación: el QR es un dibujo, no un código válido.

Para regenerarlas: servir `docs/references` con `python3 -m http.server` y abrir `venues/venues.html`; cada `.shot` es una captura.

| Archivo | Recinto | Qué enseña |
|---|---|---|
| `C1_catalogo-recintos` | todos | catálogo con eventos de distintos recintos |
| `E1_estadio-evento` | estadio | página del evento con zonas por sector |
| `E3_estadio-reserva` | estadio | reserva con sector, fila y puerta |
| `E4_estadio-entrada` | estadio | entrada con puerta, sector, fila y asiento |
| `P1_pabellon-evento` | pabellón | pista de pie y gradas numeradas |
| `P2_mis-entradas-mixtas` | pabellón y estadio | entradas de pista y de grada juntas |
| `P3_entrada-pista` | pabellón | entrada de pista, sin asiento asignado |
| `S1_sala-evento` | sala | pista de pie y palco con poco aforo |
| `F1_festival-evento` | festival | varias zonas generales, todas de pie |

## Planos (los que mandan)

Generados desde `planos.html`. **Sustituyen** a los planos cuadrados `../mobile/05e`, `../mobile/05f` y al mapa de teatro como vista de entrada. Si secciones o precios no coinciden con las demás capturas (que aún dicen "sector E2" o "Puerta 7"), valen los de aquí.

| Archivo | Qué enseña |
|---|---|
| `M1_estadio-plano` | estadio curvo, dos anillos, 38 secciones con sus asientos libres |
| `M2_estadio-lista` | lo mismo en lista, para teclado y lector de pantalla |
| `M3_estadio-seccion` | sección ampliada: filas curvas y miniplano |
| `M4_pabellon-plano` | gradas en U y pista |
| `M5_teatro-plano` | abanico: platea, anfiteatro y galería |
| `M6_sala-plano` | pista y balcón |
| `M7_festival-plano` | zonas de pie en abanico |
| `M8_arena-circular-plano` | dos anillos completos |
| `M9_estadio-plano-escritorio` | estadio apaisado, con código de sección y panel |
