# Fase 10 · Frontend

**Estado:** en revisión. Frontend y backend de `category` hechos con tests en verde; falta la revisión del usuario.

## Estado actual (para retomar)

Hecho:

- `DESIGN.md` (tokens Telón claro/oscuro con `light-dark()`, tipografía, componentes).
- Frontend en `frontend/src/`: `app/` (providers de idioma, tema, sesión y avisos; rutas), `api/` (cliente con CSRF y `ProblemDetail`, tipos y endpoints), `hooks/`, `components/`, `features/` y `pages/` (todas las pantallas del comprador, organizador y administrador), `styles/`.
- Tests: 66 en verde (`npm test`): funciones puras, cliente de API y pantallas con Testing Library y MSW (casos 6 a 17 aprobados). `npm run lint` sin errores (19 avisos de React Fast Refresh y uno de `setState` en efecto en `useQuery`) y `npm run build` correcto.
- Backend `category` (casos 1 a 5): migración `V7__event_category.sql` (por defecto `OTHER`), campo en el catálogo público y en la vista del organizador, `INVALID_CATEGORY` (400) y bloqueo con la venta abierta (`SALE_OPEN_LOCKED`). Los eventos de demo traen categoría. `./mvnw verify`: 723 tests en verde.
- Verificación visual a 390 px y 1280 px, claro y oscuro, con la API simulada. El detector de impeccable no encuentra problemas.

Pendiente:

1. Huecos de la API que el frontend cubre de forma provisional:
   - El catálogo no trae recinto, precio mínimo ni disponibilidad: se componen con N+1 llamadas (`features/catalog/catalogCards.ts`).
   - El detalle público del evento no trae `purchaseLimit`: se usa 4, el valor por defecto de la base de datos.
2. Revisión del usuario y pasadas de `critique`, `audit`, `polish` y `unslop-ui`.

Antes de tocar tests, invocar la skill `tdd`.

## Orden de trabajo

1. **Pantallas** (este documento): qué existe, para quién y con qué estados.
2. **Producto y marca:** `PRODUCT.md` (verdad del producto) y la paleta y tipografía, discutidas y aprobadas por el usuario. Luego `DESIGN.md`.
3. **Referencia visual:** imágenes generadas con IA a partir de un prompt, solo como inspiración.
4. **Construcción:** pantalla a pantalla, móvil primero, con los casos de prueba aprobados antes (skill `tdd`) y pasadas de `critique`, `audit`, `polish` y `unslop-ui`.

## Reglas de esta fase

- **Es una web responsiva, no una app nativa** (`PRODUCT.md`, plataforma `web`). **Decidido: móvil primero.** Cada pantalla se diseña y se prueba primero a 390 px; tableta (768 px) y escritorio (1280 px o más) son adaptaciones. Tiene que funcionar bien en el teléfono, incluido el mapa de asientos y el pago.
- Lo propio de la web: cada pantalla tiene su URL y se puede abrir directamente; el botón Atrás del navegador no libera una reserva; título de la pestaña y `lang` según el idioma; estados de hover y de foco de teclado en todo; los desplegables y diálogos usan `<dialog>` y `popover` nativos; sin patrones de app nativa (barra de pestañas inferior, gestos obligatorios).
- Español e inglés en toda la interfaz.
- Accesibilidad como requisito, no como acabado: mapa usable con teclado y lector de pantalla, estados que no dependen solo del color, `prefers-reduced-motion`.
- Los errores de la API llegan como `ProblemDetail` con un `code`; cada código tiene su texto en los dos idiomas.
- Nada de patrones oscuros: sin urgencia falsa ni costes ocultos. El único temporizador es el real de la reserva.
- Pila: React 19, TypeScript y Vite (ya creados en `frontend/`). Librerías de pago, ninguna.

## Mapa de navegación

```mermaid
flowchart TD
    CAT[Catálogo] --> EV[Evento]
    EV -->|Comprar| LOG{Sesión?}
    LOG -->|No| ACC[Acceso]
    ACC --> PREF
    LOG -->|Sí| PREF[Preferencias]
    PREF --> SEL[Mapa y recomendaciones]
    SEL -->|Confirmar| RES[Reserva]
    RES -->|Caduca o suelta| SEL
    RES -->|Pagar| PAG[Pago en curso]
    PAG -->|Éxito| TIC[Mis entradas]
    PAG -->|Primer rechazo| RES
    PAG -->|Segundo rechazo o sin respuesta| SEL
    TIC --> DET[Detalle de la entrada]
    RES -.-> MR[Mis reservas]
    ORG[Mis eventos] --> EDI[Crear o editar evento]
    ADM[Revisión de eventos] --> ROL[Conceder organizador]
```

## Pantallas

El modo es el de la skill `impeccable`: **Persuadir** (el visitante decide) u **Operar** (el visitante completa una tarea). Decide cuánta ambición visual cabe en cada una.

### Comprador

| # | Pantalla | Ruta | Modo | Para qué | Estados que hay que diseñar |
|---|---|---|---|---|---|
| 1 | **Catálogo** | `/` | Persuadir | Ver los eventos y entrar a uno | cargando, vacío, error, evento "próximamente", "en venta", "agotado" |
| 2 | **Evento** | `/eventos/:id` | Persuadir | Fecha, recinto, precio de cada zona, cuenta atrás de la apertura de venta | venta aún no abierta (cuenta atrás), abierta, agotada, zonas sin plazas |
| 3 | **Acceso** | `/acceso` | Operar | Iniciar sesión o crear cuenta (con cuentas de demo); vuelve a donde estaba | errores de credenciales, correo repetido, tope de peticiones |
| 4 | **Preferencias** | `/eventos/:id/preferencias` | Operar | Presupuesto por entrada, cantidad y si se necesitan asientos accesibles, viendo los precios por zona | cantidad por encima del límite, presupuesto menor que cualquier zona |
| 5 | **Mapa y recomendaciones** | `/eventos/:id/plazas` | Operar | Elegir plazas: recomendaciones arriba y mapa de asientos (SVG) o selector de cantidad en zona general; resumen y confirmar | asiento libre, reservado por otro, vendido, accesible, de acompañante, elegido; sin recomendaciones; conflicto al reservar (alguien fue más rápido); límite alcanzado; conexión en tiempo real caída |
| 6 | **Reserva** | `/reservas/:id` | Operar | Temporizador de 10 min, ampliación única de 5, resumen, soltar o pagar con tarjeta, declaración de accesibilidad si aplica | quedan 2 minutos (aviso), ampliada, caducada, soltada, límite por tarjeta, tarjeta inválida |
| 7 | **Pago en curso** | `/pedidos/:id` | Operar | Esperar a la pasarela (el temporizador se congela, máximo 2 min) y resolver | esperando, pagado, primer rechazo (vuelve a la reserva), segundo rechazo, sin respuesta, reembolsado |
| 8 | **Mis reservas** | `/reservas` | Operar | Hasta 2 reservas activas en eventos distintos, cada una con su cuenta atrás | ninguna, una, dos |
| 9 | **Mis entradas** | `/entradas` | Operar | Entradas pagadas agrupadas por evento | ninguna (con salida al catálogo), varias |
| 10 | **Detalle de la entrada** | `/entradas/:id` | Operar | Código único legible a la puerta, evento, plaza, aviso de acreditación si es accesible | normal, accesible |

### Organizador (rol `ORGANIZER`)

| # | Pantalla | Ruta | Modo | Para qué | Estados |
|---|---|---|---|---|---|
| 11 | **Mis eventos** | `/organizador` | Operar | Lista con estado: borrador, en revisión, aprobado, rechazado (con el motivo) | ninguno, cada estado |
| 12 | **Crear o editar evento** | `/organizador/eventos/nuevo`, `/:id` | Operar | Recinto, nombre, fecha, apertura de venta, límite, precios por zona y aforo; guardar y enviar a revisión | campos bloqueados según estado (en revisión, venta abierta), errores de validación, solo lectura |

### Administrador (rol `ADMIN`)

| # | Pantalla | Ruta | Modo | Para qué | Estados |
|---|---|---|---|---|---|
| 13 | **Revisión de eventos** | `/admin` | Operar | Cola de eventos en revisión; ver detalle, aprobar o rechazar con motivo (hasta 500 caracteres) | cola vacía, conflicto de aperturas a menos de 1 hora (indica el evento en conflicto) |
| 14 | **Conceder organizador** | `/admin/organizadores` | Operar | Dar el rol a una cuenta por su correo | cuenta no encontrada, administrador (no se puede cambiar) |

### Transversal

| Pieza | Qué hace |
|---|---|
| **Cabecera** | Marca, selector ES/EN, cuenta, acceso a reservas y entradas, y a organizador o administrador según rol |
| **Aviso de reserva activa** | Banda persistente con la cuenta atrás cuando hay una reserva en curso, visible en cualquier pantalla |
| **Avisos personales** | Lo que llega por `/api/me/stream` (reserva caducada, resultado del pago), anunciado a lectores de pantalla |
| **Errores y vacíos** | 404, sin permiso (403), sin sesión (401, vuelve al acceso), servicio no disponible (503 cuando cae Redis), sin conexión |
| **Navegación por teclado** | Enlace de salto al contenido, foco visible y orden lógico en todas |

## Portadas de eventos (decidido)

Imágenes **solo en la página del evento**, no en las tarjetas del catálogo (más ligero y más fácil de escanear). Son ilustraciones propias en dúo burdeos y latón, **una por categoría** (música, teatro y ópera, danza, deporte, otros), no fotos de archivo: sin problemas de derechos, coherentes y sin coste. Prompts en [fase-10-prompts.md](fase-10-prompts.md). Un evento sin categoría usa «otros». Son decorativas (`alt=""`): el título va debajo, como texto.

**Cambio de backend asociado** (pendiente, con casos de prueba por aprobar antes de escribir código): columna `category` en `event` (migración de Flyway, con valor por defecto `OTHER`), campo en la API de catálogo y en la creación y edición del organizador (con selector), y mapeo en el frontend de categoría a imagen.

## Decisiones cerradas de la interfaz

- **Tipografía:** dos familias. **Gloock** solo para títulos de evento y encabezados grandes (nombres cortos; es una serif de contraste alto con un solo grosor). **Atkinson Hyperlegible Next** para todo lo demás: texto, botones, tablas, formularios y cifras (con cifras tabulares donde se alinean). Se descarta Barlow Condensed para no tener tres familias; las cifras de las chapas van en Atkinson en negrita. Las fuentes se alojan en local (nada de Google Fonts en producción: sin dependencia externa ni dato de visita a terceros).
- **Código de la entrada:** texto grande **y QR**. El backend ya genera el código (`TicketCodes`); el QR se dibuja en el navegador con una librería de código abierto, sin servicios externos, y codifica solo ese código. Siempre se muestra también el texto, por si falla la cámara o el lector de pantalla.
- **Modo oscuro:** **entra en la v1**, con los tokens de la tabla de Telón. Sigue la preferencia del sistema y hay un interruptor visible. Se prueba cada pantalla en los dos modos.
- **Móvil primero**, tres tipos de mapa, portadas por categoría, tres rasgos de personalidad: ver arriba.
- **Fuera de esta fase:** historial de pedidos (no hay endpoint), cola de espera (v1.1), editor de recintos.

## Dirección visual (aprobada)

Punto de partida: tirada de `impeccable concept-seed` (modo Operar, `seed:3093df29476ef1c7`), reducida a lo que sirve para todo tipo de recinto: paleta, tipografía, densidad y los tres rasgos de personalidad de arriba. Navegación y controles, los estándar.

- **El estado nunca depende solo del color:** asiento libre = butaca con contorno, ocupado = butaca rellena de tinta, tu elección = butaca burdeos con chapa de latón, accesible = butaca con símbolo, acompañante = butaca con más; sector agotado = trama y texto.
- **Una tonalidad por zona** en mapa, precios y resumen; el tiempo de la reserva se dibuja como longitud además de cifras.
- **Lo que se rechaza:** la cabecera azul con foto, la urgencia roja y el precio que cambia al pagar.

### Paleta elegida: Telón

Burdeos de terciopelo de teatro con latón. Elegida por el usuario entre nueve candidatas. Vista en claro y oscuro (con contrastes calculados) en `docs/fases/fase-10-telon.html`.

| Token | Claro | Oscuro |
|---|---|---|
| Fondo | `#F6F3F2` | `#140D10` |
| Superficie | `#FFFFFF` | `#1E1418` |
| Línea | `#DDD3D6` | `#3A2830` |
| Tinta | `#1A1215` | `#F4EDEF` |
| Texto secundario | `#5E4F55` | `#B9A9AF` |
| Marca (botón) y texto sobre él | `#7A1631` / `#FFFFFF` | `#E26A87` / `#1A0E12` |
| Barra superior | `#7A1631` | `#3A1020` |
| Zona 1 (latón) | `#B8892B` | `#D9B04E` |
| Zona 2 (verde azulado) | `#2E6F73` | `#5BB5B8` |
| Zona 3 (índigo) | `#4A4E9C` | `#9EA3F0` |
| Elegido | `#7A1631` | `#F08FA8` |
| Error | `#C2410C` | `#FF8F66` |

**Modo oscuro:** no es el claro invertido. El fondo conserva el matiz burdeos (no es gris neutro), el botón pasa de burdeos a un rosa-burdeos claro con texto oscuro (el burdeos sobre oscuro no contrasta) y los tonos de zona se aclaran. Todos los pares de texto cumplen 4,5:1 en los dos modos (el más bajo, texto sobre botón en oscuro, 6,0:1).

**Reglas de uso:** el latón se usa para zonas, marcas y detalles, nunca para texto sobre fondo claro (no llega a 3:1). El burdeos queda reservado para la marca, la acción principal y la elección; el error va en naranja rojizo para no confundirse con él.

### Personalidad (propuesta, a decidir)

Ver `docs/fases/fase-10-personalidad.html` (ábrelo en el navegador; usa las fuentes de Google). La idea: pocos rasgos, siempre los mismos, y todo lo demás estándar y plano. **Tiene que valer para teatros, pabellones, estadios y salas**, así que nada es exclusivo del teatro (se descartaron el telón y los reposabrazos).

1. **La butaca** como átomo de la marca, como pictograma de asiento visto de frente (respaldo, dos reposabrazos cortos y cojín): el icono del logo, cada asiento del mapa (no círculos), el selector de cantidad y los estados vacíos. **La «i» del logo ya no es una butaca:** probado en render, se leía como un tallo con base (una forma que no conviene) y, sin reposabrazos, el icono parecía un candado. La marca de texto va limpia y su punto es la chapa de latón.
2. **La chapa de latón numerada:** letra de fila, número de asiento, sector, puerta, código de la entrada y cifras de la cuenta atrás.
3. **Tarjetas con forma de entrada:** muesca a cada lado y línea de perforación, en eventos, reservas y entradas.

**Plano del recinto** (referencias `M1` a `M9` en `docs/references/venues/`). Las mismas reglas para todos los recintos:

- **Forma real:** estadio curvo con dos anillos, pabellón en U, teatro en abanico, arena circular. Nunca bloques cuadrados.
- **Disponibilidad desde fuera:** cada sección lleva escrito cuántos asientos libres quedan y se llena de color en proporción. El tono indica el precio. Agotada: gris, borde discontinuo y un 0.
- **Dos pasos:** plano, y al tocar una sección, sus filas con las butacas. Las zonas generales pasan a elegir cantidad.
- **Plano o Lista** siempre a la vista; la lista tiene los mismos datos y es la vía principal para teclado y lector de pantalla.
- **Móvil:** el estadio va en vertical para que las secciones ronden los 44 px; en escritorio va apaisado y añade el código de sección.

**Qué falta en el backend** (por aprobar, con sus casos de prueba):

- Cada sección puede ser una `Zone` (mismo precio, su propia disponibilidad), sin cambiar el modelo. Los datos de demo necesitan recintos con muchas más zonas.
- La disponibilidad se pide hoy zona a zona: con 38 secciones serían 38 peticiones. Hace falta un endpoint con la de todo el evento.
- La forma de cada sección no existe en el modelo. Propuesta: plantillas de plano en el frontend, porque los recintos son predefinidos.
- La puerta de acceso tampoco existe: se quita del diseño salvo que se añada.

Cambios respecto al borrador anterior: se descarta el solapamiento de filtros de color (no funciona en móvil); en móvil, asientos de al menos 28 px y, como alternativa para teclado y lector de pantalla, una lista por fila. Los títulos de evento usarían una tipografía con carácter (Gloock en la exploración) y el resto Atkinson Hyperlegible Next y Barlow Condensed. Sin ornamentos en botones, formularios ni tablas, y sin textos «de teatro» en los mensajes.

### Prompts para generar imágenes

Todos (logo, cada pantalla, desplegables, diálogos, avisos y errores, en claro y oscuro) están en [fase-10-prompts.md](fase-10-prompts.md).

## Git recomendado

Hecho. Estos commits incluyen también el código de la [fase 11](fase-11.md), que estaba sin confirmar en las mismas carpetas.

```bash
git add DESIGN.md
git commit -m "docs(phase-10): add the design system"

git add frontend/package.json frontend/package-lock.json frontend/vite.config.ts frontend/src/vite-env.d.ts frontend/src/test
git commit -m "test(frontend): set up Vitest, Testing Library and MSW"

git add frontend/src/lib frontend/src/i18n frontend/src/api frontend/src/assets
git commit -m "feat(frontend): add formatting, countdown, translations and the API client"

git add frontend/src/app frontend/src/hooks frontend/src/components frontend/src/styles frontend/src/main.tsx frontend/src/App.tsx
git commit -m "feat(frontend): add providers, routes, shell and the Telón styles"

git add frontend/src/features frontend/src/pages
git commit -m "feat(frontend): add buyer, organizer and admin screens"

git add backend/src/main backend/src/test
git commit -m "feat(catalog): add an event category chosen by the organizer"

git add docs/fases/fase-10.md docs/fases/README.md
git commit -m "docs(phase-10): record frontend progress"
```
