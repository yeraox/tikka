# Fase 10 · Prompts para imágenes de referencia

Solo como inspiración visual. Los generadores de imágenes estropean el texto: pide varias versiones, quédate con la composición y el ambiente, y no copies las cifras ni las palabras. La paleta es Telón ([fase-10.md](fase-10.md)).

## Cómo usarlos

0. **Es una web responsiva, no una app nativa:** nada de barra de pestañas nativa ni de interfaz del sistema. Las pantallas se piden en móvil (390 px) y en escritorio (1440 px); la tableta se deduce.
1. **Pantallas:** copia el bloque **BASE** (o **BASE ESCRITORIO** para organizador y administrador) y pega después el bloque de la pantalla. Siempre los dos, en ese orden.
2. **Modo oscuro:** añade al final el bloque **OSCURO**.
3. **Mapas de asientos:** añade también el bloque **ASIENTOS**.
4. **Logo y portadas:** son prompts independientes, no llevan BASE.
5. **Solo lo pedido:** cada prompt lleva un bloque *STRICT SCOPE* para que la IA no añada elementos. Si aun así inventa algo (barras de pestañas, iconos, textos), repite la imagen añadiendo al final: *"Remove everything that was not requested: [lista de lo que sobra]"*.

Las imágenes se piden de una en una. Cuando tengas las que te gusten, dime cuáles y qué cambiarías.

---

## Logo

Pide a la IA una **hoja de logo** (versión normal, de un solo color y sobre burdeos): así ves cómo aguanta.

**Cómo terminarlo (gratis):** ningún generador entrega un logo profesional listo. Elige el concepto, vectoriza la imagen con Inkscape (*Trazar mapa de bits*) o rehazla sobre ella en Figma o Inkscape, comprueba que se lee a 16 px (favicon) y exporta SVG. El texto "tikka" debe estar bien escrito: si sale mal, se rehace con una tipografía real.

**Logo · Icono de butaca + marca de texto limpia** (revisado: la «i» ya no es una butaca)

La «i» convertida en butaca se leía como algo que no debía (un tallo con base), y la butaca sin reposabrazos se parece a un candado. Por eso la marca de texto va limpia, con la chapa de latón como punto, y la butaca vive en el icono con reposabrazos y patas.

```text
A professional vector logo sheet for a ticketing brand called "tikka" (all lowercase, exactly the letters t, i, k, k, a). Main item: a horizontal lockup. On the left, a square icon: a rounded square in solid burgundy #7A1631 containing, in white, a simple front-view SEAT pictogram, the kind used for seat maps and cinema or stadium seat icons: a wide rounded-rectangle backrest (about as wide as it is tall), a clear armrest on each side, a flat cushion and two tiny legs, drawn with simple geometric shapes and even proportions, with a small round brass #B8892B number plate on the backrest. It must read as a chair at a glance, and must NOT look like a padlock, a keyhole, a person or any suggestive shape. On the right, the wordmark "tikka" in a custom geometric-humanist sans, sturdy even strokes, tight deliberate spacing, in burgundy #7A1631; all letters completely plain and upright, the "i" an ordinary letter "i" whose dot is a round brass #B8892B number plate with a thin inner ring. Below the main lockup, on the same sheet: the wordmark alone, a single-colour near-black #1A1215 version, a reversed white version on a solid burgundy rectangle, and the icon alone at large size, 32 px and 16 px. Pure white sheet background, generous margins. Flat vector, crisp edges, no gradients, no shadows, no 3D, no mockups, no taglines, no extra words, no extra symbols. Draw only the items listed above, nothing else: no additional logos, variants, icons, labels, captions or decorations. Sophisticated, warm, memorable, a touch playful.
```

---

## Bloques comunes

**BASE** (móvil, 390×760: el área visible de un navegador móvil)

```text
A single high-fidelity UI mockup of one screen of "tikka", a ticket-selling WEBSITE (responsive web page, not a native app), shown as it renders in a mobile browser viewport of 390x760 px portrait (the visible area below the address bar), flat and front-on on a plain light-grey backdrop. No phone frame, no browser address bar, no native tab bar, no iOS or Android system UI, no hands, no 3D perspective, no collage, no real-company logos. It must read as a polished shipping product built from standard components, never as an illustration. The interface text is in Spanish.

STYLE: flat colour only; 1 px hairlines; an 8 px grid; 12 to 16 px radii; touch targets of at least 44 px; tabular lining numerals. A hyperlegible humanist sans for text (Atkinson Hyperlegible style) and a condensed grotesque for tags, prices and big numerals (Barlow Condensed style). Palette: ground #F6F3F2, surface #FFFFFF, hairline #DDD3D6, ink #1A1215, secondary text #5E4F55, burgundy #7A1631 (brand, primary action, selection), brass #B8892B, deep teal #2E6F73 and indigo #4A4E9C (zone colours), burnt orange #C2410C (errors only). The top bar is solid burgundy with the lowercase wordmark "tikka" in white. A state is always shown with a shape or icon plus text, never by colour alone. Mood: sophisticated, calm, precise and warm, like a well-run box office. Confident, not corporate.

BRAND DEVICES (use them with restraint; everything else stays plain, flat and standard): (1) the SEAT as the brand atom, a simple front-view icon made of a rounded backrest, two short armrests and a cushion, used for seats, quantity steppers and empty states; (2) the ROUND BRASS NUMBER PLATE, used for row letters, seat numbers, sector and gate numbers, ticket codes and countdown numerals; (3) ADMISSION-TICKET SHAPES for event, reservation and ticket cards, with a semicircular notch on each side of a dashed perforation. The wordmark is lowercase "tikka" where the letter "i" is a plain letter whose dot is a brass number plate; the seat lives in the icon, not in the letters. The brand must work for theatres, arenas, stadiums and clubs alike: no theatre-only imagery (no curtains, no stage props).

STRICT SCOPE: draw ONLY the elements listed in this prompt. Do not add any extra screen element, section, button, tab, tab bar, menu, icon, badge, label, banner, illustration, decorative shape, placeholder text, watermark or caption that is not explicitly requested. Do not rename, reword or reorder the requested texts, and do not invent numbers, dates, names or prices. If something is not mentioned, it does not exist. Empty space is fine; leave it empty.

AVOID: purple or blue gradients, neon, Ticketmaster-style blue header, stock photos, emoji, 3D blobs, glassmorphism, glow or stacked drop shadows, evenly stacked identical rounded cards, centered hero, decorative eyebrow labels, 01/02/03 numbering, lorem ipsum, gibberish text. All text crisp, correctly spelled and exactly as given.
```

**BASE ESCRITORIO** (organizador y administrador, 1440×900)

```text
A single high-fidelity UI mockup of one screen of "tikka", a ticket-selling WEBSITE (responsive web page), 1440x900 px desktop browser viewport shown flat and front-on, no browser chrome, no device frame, no collage, no real-company logos. It must read as a polished shipping website built from standard web components (top bar, tables with sortable headers, forms, buttons, tags, a left navigation rail only where the screen says so), never as an illustration. The interface text is in Spanish.

STYLE: flat colour only; 1 px hairlines; an 8 px grid; 8 to 12 px radii; tabular lining numerals; dense but breathable. A hyperlegible humanist sans for text (Atkinson Hyperlegible style) and a condensed grotesque for numerals and tags (Barlow Condensed style). Palette: ground #F6F3F2, surface #FFFFFF, hairline #DDD3D6, ink #1A1215, secondary text #5E4F55, burgundy #7A1631 (brand, primary action, selection; used for the navigation rail header and primary buttons), brass #B8892B, deep teal #2E6F73, indigo #4A4E9C (status and zone colours), burnt orange #C2410C (errors only). A status is always a tag with an icon and text, never colour alone. Mood: sophisticated, calm, precise, warm.

STRICT SCOPE: draw ONLY the elements listed in this prompt. Do not add any extra screen element, section, button, tab, tab bar, menu, icon, badge, label, banner, illustration, decorative shape, placeholder text, watermark or caption that is not explicitly requested. Do not rename, reword or reorder the requested texts, and do not invent numbers, dates, names or prices. If something is not mentioned, it does not exist. Empty space is fine; leave it empty.

AVOID: purple or blue gradients, neon, stock photos, emoji, 3D, glassmorphism, glow or stacked drop shadows, decorative eyebrow labels, 01/02/03 numbering, big hero banners, lorem ipsum, gibberish text. All text crisp, correctly spelled and exactly as given.
```

**ASIENTOS** (para los mapas)

```text
SEAT MAP RULES: the map shows ONE zone at a time (a segmented control above it selects "Platea 58 €", "Anfiteatro 42 €" or "Galería 28 €"), with the stage or pitch edge as a slim dark bar labelled "ESCENARIO" or "CAMPO" above it, and the zone area tinted softly with the zone colour. Every seat is drawn as a small FRONT-VIEW SEAT icon (a rounded backrest, two short armrests and a cushion), never as a plain circle, in rows with row letters at the left and an aisle gap in the middle. Seat state is told apart by shape and fill, never by colour alone: free = outlined seat with white fill; taken = solid ink-black seat; selected = solid burgundy seat with a small round brass number plate on its backrest; accessible = outlined seat with a wheelchair symbol on the backrest; companion seat = outlined seat with a small plus on the backrest. Seats are large enough for a thumb (about 28 px wide). A compact legend row sits under the map.
```

**OSCURO** (añadir al final de cualquier prompt)

```text
RENDER IT IN DARK MODE: ground #140D10 (a deep warm burgundy-black, not neutral grey), surfaces #1E1418 with 1 px #3A2830 lines, top band #3A1020 with the white wordmark, text #F4EDEF, secondary text #B9A9AF. Zone colours lighter so they keep contrast: brass #D9B04E, teal #5BB5B8, periwinkle #9EA3F0, with dark text on them. Primary button rose-burgundy #E26A87 with dark text #1A0E12. Selected state ringed in #F08FA8. Errors in #FF8F66. Same flat style: no glow, no neon, no gradients.
```

---

## Pantallas del comprador (móvil; versiones de escritorio al final)

**01 · Catálogo**

```text
SCREEN: event catalogue "Eventos". Top bar as in the base. Under it a short search field "Buscar un evento". A vertical list of five event cards, no photos, each shaped like an admission ticket (a semicircular notch top and bottom at the divider and a dashed perforation line between the date block and the information): each card has a flat typographic date block on the left (a big "14" over "FEB"), the event name ("Noches de Cámara", "Final Liga de Pádel", "Rock en el Pabellón", "Gala de Danza", "Ópera: La Traviata"), venue and time, "desde 28 €", and a status tag with an icon and text: "En venta", "Abre en 2 h 14 min", "Agotado". One row is in the "Abre en 2 h 14 min" state and one in "Agotado" (muted, not clickable looking). Each row is a standard list item with a chevron.
```

**02 · Evento (venta abierta)**

```text
SCREEN: event page "Noches de Cámara", sale open. Top bar with a back arrow. A full-width cover illustration at the top, 16:9, a flat duotone burgundy-and-brass editorial illustration of the event category (see the cover prompts; no text inside the image), with the title block directly below it, no text over the image: the date "Sáb 14 feb · 21:00", the title, "Teatro Alameda". A short two-line description. A section "Zonas y precios" with three rows, each with a zone colour chip, name, a one-line note and the price: "Platea · fila A a K · 58 €", "Anfiteatro · 42 €", "Galería · 28 €", each with availability text ("Quedan pocas", "Disponible", "Agotada" with an icon). A sticky bottom bar with the label "Desde 28 € · precio final" and a full-width burgundy button "Comprar entradas".
```

**02b · Evento (venta aún no abierta)**

```text
SCREEN: the same event page "Noches de Cámara" before the sale opens. In place of the buy button, a clear block "La venta abre en" with three round brass number plates with large condensed numerals "02", "14", "05" labelled "HORAS", "MIN", "SEG", and the line "Cuando llegue a cero podrás elegir tus entradas", and underneath the opening date "Hoy a las 12:00". The bottom bar button is disabled, outlined, labelled "Disponible a las 12:00". Zones and prices are visible but marked "Aún no disponible". No fake urgency, no red, no flashing.
```

**03 · Acceso**

```text
SCREEN: sign in / create account. A top bar with only the wordmark. A segmented control "Entrar | Crear cuenta" (Entrar selected). Fields with visible labels above them: "Correo electrónico", "Contraseña" with a show/hide control. A full-width burgundy button "Entrar". Below, a quiet section "Cuentas de demostración" with two tappable chips "comprador@demo" and "organizador@demo". A short helper line "Tu sesión se mantiene en este dispositivo". One field shows an error state with an icon and the message "El correo o la contraseña no coinciden".
```

**04 · Preferencias**

```text
SCREEN: purchase preferences, titled "¿Cómo quieres ir?", subtitle "Noches de Cámara · sáb 14 feb". Three controls: a stepper "Número de entradas" showing 2 with minus and plus buttons and the note "Máximo 4 por evento"; a budget control "Presupuesto por entrada" with a slider at 60 € and the numeric value; a switch "Necesito asientos accesibles" with a short explanation "Lo declaras ahora y lo acreditas en la puerta". Below, a live list of zones that fit the budget: "Platea 58 € · encaja", "Anfiteatro 42 € · encaja", "Galería 28 € · encaja", each with a check icon and text. A bottom button "Ver asientos".
```

**05 · Mapa y recomendación** (usa BASE + ASIENTOS)

```text
SCREEN: seat selection, zone with numbered seats. Top bar with the event title and subtitle "Teatro Alameda · sáb 14 feb · 21:00". Filter chips: "2 entradas", "hasta 60 €", "Accesible" (off). A notice strip: "F11 acaba de ocuparse. Te proponemos F12–F13." A segmented control selects one zone at a time ("Platea 58 €" selected in brass, "Anfiteatro 42 €", "Galería 28 €"); the seat map takes half of the screen and shows only the selected zone with theatre-seat icons; seats F12 and F13 are selected (burgundy with a brass plate). A white bottom sheet with a hairline: "Recomendado para 2 personas", a card "Platea · fila F · asientos 12–13", "116,00 € en total · 58,00 € cada una · precio final", a full-width burgundy button "Reservar 2 asientos" and a quiet text button "Elegir en el mapa".
```

**05b · Zona general** (sin asientos)

```text
SCREEN: general admission zone "Pista" for the event "Rock en el Pabellón". No seat map: a simple standing-area diagram seen from above (a rounded rectangle labelled "PISTA" in front of a stage bar labelled "ESCENARIO") with a horizontal availability bar "Quedan 38 de 200" and a small text "Aforo limitado, sin asiento asignado". A large stepper "Entradas" with minus, the number 3 and plus, and the note "Máximo 4 por evento". Summary row "3 × 35,00 € = 105,00 € · precio final". A full-width burgundy button "Reservar 3 entradas". One state worth seeing: a message "Solo caben 2 más con tu límite" with an icon.
```

**05c · Mapa con accesibilidad activada** (usa BASE + ASIENTOS)

```text
SCREEN: seat selection with the "Accesible" filter switched on. Non-accessible seats are dimmed with hollow dashed outlines; accessible seats (rounded squares with a wheelchair symbol) and their adjacent companion seats (rounded squares with a plus) are prominent. Seats K3 (accessible) and K4 (companion) are selected. A bottom sheet "Asiento accesible + acompañante", a checkbox with text "Declaro que necesito un asiento accesible. Lo acreditaré en la puerta; Tikka no guarda ningún documento.", the price "58,00 € + 58,00 €" and a full-width burgundy button "Reservar 2 asientos".
```

**06 · Reserva con temporizador**

```text
SCREEN: "Tu reserva". Below the top bar, a large "fader": the text "Te quedan 07:42" in big condensed numerals above a horizontal bar whose filled length equals the remaining time out of 10:00, with a small tick at 02:00, and beside it a quiet button "Ampliar 5 min (solo una vez)". A summary list: "Noches de Cámara · Teatro Alameda", "Platea · fila F · asientos 12 y 13", "Total 116,00 € · precio final". A card payment form (card number, expiry, security code) with visible labels. A full-width burgundy button "Pagar 116,00 €". A note "El tiempo se detiene mientras se procesa el pago." and a quiet text button "Soltar los asientos".
```

**06b · Reserva con poco tiempo**

```text
SCREEN: the same reservation screen with 01:48 left. The fader bar is nearly empty and now shows a warning icon next to the numerals and the sentence "Te queda menos de 2 minutos" in burnt orange with an icon, plus a prominent but calm button "Ampliar 5 min". Nothing flashes or shakes. The rest as before.
```

**07a · Pago en curso**

```text
SCREEN: payment in progress. Centred calm block on the ground colour: a simple ring progress indicator (not a spinner gimmick) with the text "Procesando tu pago…", under it "Tus asientos están a salvo. El tiempo está detenido (máximo 2 minutos)." and a small summary "Platea · F12, F13 · 116,00 €". No buttons except a quiet "Volver más tarde".
```

**07b · Pago correcto**

```text
SCREEN: payment succeeded. A confirmation block with a check icon in a burgundy circle, the title "¡Entradas listas!", the text "Hemos reservado Platea F12 y F13 para Noches de Cámara, sáb 14 feb · 21:00". Below, a compact ticket preview with a notch on each side and a dashed perforation line, showing a short code "TKK-7QX4-M2" in condensed numerals. Full-width burgundy button "Ver mis entradas" and quiet "Volver al catálogo".
```

**07c · Primer pago rechazado**

```text
SCREEN: payment declined, first time. A notice with an icon and the title "El banco ha rechazado el pago", text "Tus asientos siguen reservados. Prueba con otra tarjeta." and the timer text "Te quedan 05:12". Below, the card form again, empty, with a focus ring on the card number. Full-width burgundy button "Pagar 116,00 €". Calm tone, no red alarm, only the burnt-orange icon and title.
```

**07d · Asientos liberados**

```text
SCREEN: reservation released. A neutral block with an icon and the title "Hemos liberado tus asientos", text "No se pudo completar el pago, así que Platea F12 y F13 vuelven a estar a la venta. Puedes volver a intentarlo." Two buttons: primary burgundy "Elegir otros asientos" and quiet "Volver al catálogo". Same layout works for "se acabó el tiempo".
```

**08 · Mis reservas**

```text
SCREEN: "Mis reservas". Two reservation cards in different events, each with the event name, venue, date, seats ("Platea · F12, F13"), a mini fader bar with remaining time ("07:42" and "03:10") and a burgundy button "Continuar" plus a quiet "Soltar". A small line at the top "Puedes tener hasta 2 reservas activas". The card with 03:10 has a warning icon and text. No photos.
```

**09 · Mis entradas**

```text
SCREEN: "Mis entradas". Tickets grouped by event with a group header ("Noches de Cámara · sáb 14 feb"). Each ticket is a horizontal ticket-shaped card with a notch on each side and a dashed perforation, showing "Platea · fila F · asiento 12", the short code in condensed numerals and a chevron. One ticket is accessible and has a wheelchair icon with the text "Acreditar en la puerta". A second group with a past event muted. An alternative empty state is not needed here.
```

**09b · Mis entradas vacío**

```text
SCREEN: "Mis entradas" with no tickets yet. A calm empty state: a simple outlined ticket illustration built from flat shapes (not clip-art), the title "Aún no tienes entradas", text "Cuando compres, aparecerán aquí con su código." and a burgundy button "Ver eventos".
```

**10 · Detalle de la entrada**

```text
SCREEN: ticket detail. A tall ticket-shaped card with notches on both sides and a dashed perforation line splitting it in two: top part with "Noches de Cámara", "Teatro Alameda", "Sáb 14 feb · 21:00" and "Platea · fila F · asiento 12"; bottom part with a very large readable code "TKK-7QX4-M2" in condensed numerals with spaced characters, and a square QR code (black on white, with its quiet margin, plain, no logo in the middle). Under the card the note "Enseña este código en la puerta" and, for accessible tickets, "Lleva tu tarjeta o certificado de discapacidad". Increase the brightness feel: a clean white card on the ground colour.
```

---

## Desplegables, diálogos y avisos (móvil; en escritorio son los mismos componentes más anchos)

**T1 · Menú de cuenta** (desplegable de la cabecera)

```text
SCREEN: the catalogue screen behind a dimmed overlay, with an account menu open as a dropdown sheet from the top right: the user "Lucía Martín", "lucia@demo", then items with icons "Mis reservas", "Mis entradas", a language segmented control "ES | EN", a theme control "Claro · Oscuro · Sistema" and "Cerrar sesión". Standard menu semantics, clear focus ring on the first item.
```

**T2 · Aviso de reserva activa** (banda persistente)

```text
SCREEN: the catalogue screen with a persistent slim band fixed under the top bar: a small fader bar and the text "Reserva activa · Noches de Cámara · 07:42" with a chevron and the label "Continuar". Show it clearly but unobtrusively, in burgundy tint with white text, above the list.
```

**T3 · Avisos personales** (toast)

```text
SCREEN: the seat map screen behind, with a toast anchored at the bottom of the viewport: an icon, the title "Tu reserva ha caducado", text "Platea F12 y F13 vuelven a estar a la venta." and a button "Elegir otros". A second toast variant stacked above it, smaller: "Pago confirmado · Noches de Cámara". Both with a close control.
```

**T4 · Detalle de un asiento** (tooltip o ficha al tocar)

```text
SCREEN: the seat map with a small bottom card open after tapping a seat: "Platea · fila F · asiento 12", a zone colour chip, "58,00 €", an "Accesible" tag with icon (or "Estándar"), the state text "Libre" and two buttons "Añadir" (burgundy) and "Cerrar". The tapped seat is highlighted with a ring in the map above.
```

**T5 · Diálogo de confirmación**

```text
SCREEN: the reservation screen dimmed behind a standard modal dialog: title "¿Soltar los asientos?", text "Platea F12 y F13 volverán a estar a la venta y otras personas podrán reservarlos.", a primary button "Sí, soltar" in burnt orange outline style and a default-focused button "Mantener la reserva" in burgundy. Clear focus ring.
```

**T6 · Idioma** (hoja inferior)

```text
SCREEN: a bottom sheet over a dimmed screen titled "Idioma" with two radio rows "Español" (selected, check mark) and "English", and a button "Listo".
```

**E1 · Página no encontrada (404)**

```text
SCREEN: not found. A calm centred layout: a simple flat illustration built from geometric shapes of an empty theatre seat with a raised seat (not clip-art), the title "No encontramos esta página", text "Puede que el evento ya no exista o que el enlace esté mal." and buttons "Ir al catálogo" (burgundy) and quiet "Volver".
```

**E2 · Servicio no disponible (503)**

```text
SCREEN: service unavailable. A centred block with an icon and the title "Estamos recuperando las reservas", text "Puedes seguir viendo eventos, pero no reservar en este momento. Lo intentaremos otra vez en unos segundos." and a small line "Último intento: hace 12 s" with a button "Reintentar ahora". No red, only the orange icon.
```

**E3 · Sin conexión**

```text
SCREEN: offline. A slim banner under the top bar "Sin conexión · el mapa no se actualiza en directo" with an icon, over a seat map screen where seats keep their last state but a small label "Datos de hace 1 min" appears on the map. The reserve button is disabled with the text "Reconecta para reservar".
```

---

## Organizador (escritorio)

**11 · Mis eventos** (usa BASE ESCRITORIO)

```text
SCREEN: "Mis eventos" for an organizer. Left navigation rail in burgundy with items "Mis eventos" (active) and "Cuenta". Main area: page title, a primary button "Crear evento", and a table with sortable headers: Nombre, Recinto, Fecha, Apertura de venta, Estado. Five rows; Estado is a tag with icon and text: "Borrador", "En revisión", "Aprobado", "Rechazado". The "Rechazado" row expands to show the reason in a quiet panel: "Motivo: la apertura de venta coincide con otro evento." Row actions as an overflow menu.
```

**12 · Crear o editar evento**

```text
SCREEN: edit event "Noches de Cámara". Left rail as before. A two-column form: left column "Datos" with Nombre, Recinto (a select showing "Teatro Alameda"), Fecha y hora, Apertura de venta, Límite por persona; right column "Precios y aforo" with one row per zone "Platea", "Anfiteatro", "Galería", each with price in euros and, for general zones, capacity. Because the sale is open, price and zone fields are disabled with a lock icon and the inline message "Con la venta abierta solo puedes cambiar el nombre y la fecha". A sticky footer with a quiet "Guardar borrador" and a burgundy "Enviar a revisión". One field with a validation error and an icon.
```

---

## Administrador (escritorio)

**13 · Revisión de eventos**

```text
SCREEN: admin review queue. Left rail with "Revisión" (active) and "Organizadores". Main area split: a list on the left of events in review (name, organizer, sale opening), and a detail panel on the right with the selected event "Noches de Cámara": venue, date, sale opening, limit, price per zone table, and two buttons "Aprobar" (burgundy) and "Rechazar" (outline). A callout with an icon in burnt orange: "La apertura de venta está a menos de 1 hora de «Final Liga de Pádel». Cambia la hora antes de aprobar."
```

**13b · Rechazar con motivo** (diálogo)

```text
SCREEN: the review screen dimmed behind a modal "Rechazar evento": a multi-line text area "Motivo (obligatorio)" with a counter "0 / 500", a quiet button "Cancelar" and a primary button "Rechazar evento" disabled until a reason is typed. Clear focus ring.
```

**14 · Conceder organizador**

```text
SCREEN: "Organizadores". Left rail as before. A short form card: field "Correo de la cuenta", a button "Conceder rol de organizador", and a feedback area. Below, a table "Organizadores actuales" with name, email and date granted. Show two states in the same screen: a success message with an icon "Lucía Martín ya es organizadora" and, above the field, an error example "No encontramos ninguna cuenta con ese correo" with an icon.
```

---

## Versión escritorio del comprador (referencia)

**05d · Mapa en escritorio** (BASE ESCRITORIO + ASIENTOS)

```text
SCREEN: seat selection at desktop width for "Noches de Cámara". Top bar burgundy full width. Two columns: a wide seat map on the left (about 65 %) and a sticky right panel with "Tu selección", the recommendation card "Platea · fila F · asientos 12–13", the total "116,00 € · precio final", the burgundy button "Reservar 2 asientos" and a collapsed "Filtros: 2 entradas · hasta 60 € · Accesible". The notice strip "F11 acaba de ocuparse" sits above the map.
```

**01d · Catálogo en escritorio** (BASE ESCRITORIO)

```text
SCREEN: event catalogue "Eventos" at desktop width, with a top bar in burgundy (wordmark left, links "Eventos", "Mis entradas", a language toggle "ES | EN" and an account menu right). A search field and filter chips "Este mes", "Teatro", "Música", "Deporte", "Con accesibilidad". A responsive grid of event cards, three per row, no photos: a flat typographic date block, the event name, venue and time, "desde 28 €", and a status tag with icon and text ("En venta", "Abre en 2 h 14 min", "Agotado"). Visible hover and keyboard-focus ring on one card.
```

**02d · Evento en escritorio** (BASE ESCRITORIO)

```text
SCREEN: event page "Noches de Cámara" at desktop width. Two columns: the left (about 60 %) has a wide 16:9 cover illustration (flat duotone burgundy and brass, no text inside) and below it the title block (date, title, venue), the description and a small venue plan with the three zones as coloured sheets; the right is a sticky card "Zonas y precios" with the three zones, their prices and availability, and a full-width burgundy button "Comprar entradas". Top bar as in the catalogue.
```

**06d · Reserva y pago en escritorio** (BASE ESCRITORIO)

```text
SCREEN: reservation and payment at desktop width. Left (about 60 %): the card payment form with visible labels and the button "Pagar 116,00 €". Right: a sticky summary card with the large fader "Te quedan 07:42" (a bar whose length equals the remaining time out of 10:00, a tick at 02:00), "Ampliar 5 min (solo una vez)", the list "Noches de Cámara · Platea · fila F · asientos 12 y 13", "Total 116,00 € · precio final" and a quiet text button "Soltar los asientos".
```

**09d · Mis entradas en escritorio** (BASE ESCRITORIO)

```text
SCREEN: "Mis entradas" at desktop width. Tickets grouped by event in a two-column grid of ticket-shaped cards with a notch on each side and a dashed perforation, each showing the event, "Platea · fila F · asiento 12", the short code in condensed numerals and a button "Ver entrada". Top bar as in the catalogue.
```

---

## Portadas de eventos (ilustraciones por categoría)

Solo en la página del evento (no en el catálogo). Cinco categorías: **música**, **teatro y ópera**, **danza**, **deporte** y **otros** (la de reserva). Se generan con el mismo bloque de estilo para que parezcan una familia. Formato 16:9 a 1600×900, con el motivo en el 60 % central porque en móvil se recorta a unos 390×220. Sin texto dentro de la imagen. Si el modo oscuro se ve demasiado luminoso, se genera una segunda serie con el bloque **PORTADA OSCURA**.

**PORTADA (estilo común, pegar siempre primero)**

```text
A flat editorial vector illustration, 16:9 landscape, for an event cover on a ticketing website. Strictly duotone: deep burgundy #7A1631 and brass #B8892B on a warm off-white ground #F6F3F2, with near-black #1A1215 only for tiny accents. Bold simple geometric shapes, generous empty space, confident silhouettes, no outlines, no gradients, no textures, no grain, no shadows, no 3D, no photographic look. Viewpoint: from the audience, so that the bottom of the image shows a row of seat backs in burgundy (simple rounded shapes) and the event category's scene glows in brass above them. The subject sits inside the central 60 % of the width so the image can be cropped to a 16:9 or wider banner. No text, letters, numbers, logos or recognisable people's faces. Draw only the scene described below and nothing else: no extra objects, props, symbols, borders, frames, signatures or watermarks. Sophisticated, warm, calm, a little playful; the kind of image a good poster designer would make with only two inks. Avoid clip-art, stock-photo, neon and purple-blue gradients.
```

**Música** (conciertos de cualquier género)

```text
CATEGORY: live music. A brass-coloured abstract concert scene above the seat backs: a stage platform with an acoustic guitar, a drum kit and a microphone stand drawn as simple geometric silhouettes, with a few radiating brass lines suggesting sound and light. Burgundy seat backs in the foreground.
```

**Teatro y ópera**

```text
CATEGORY: theatre and opera. A brass-coloured stage above the seat backs: a proscenium arch shape with a single spotlight cone falling on a lone chair, and two simple mask silhouettes in burgundy on the side as a discreet nod to theatre. Burgundy seat backs in the foreground.
```

**Danza**

```text
CATEGORY: dance. A brass-coloured stage with one dancer in a dynamic leaping pose, drawn as a single flowing geometric silhouette without a face, a long skirt or ribbon of burgundy sweeping across the scene. Burgundy seat backs in the foreground.
```

**Deporte**

```text
CATEGORY: sport. A brass-coloured arena scene above the seat backs: a simple court or pitch seen in perspective as a rounded rectangle with centre line and circle, one plain burgundy ball with no markings floating above it, two soft brass floodlight beams from the upper corners. No rackets, goals, nets, hoops or anything that points to one particular sport. Burgundy seat backs in the foreground.
```

**Otros** (portada por defecto)

```text
CATEGORY: general event. A brass-coloured abstract stage above the seat backs: a plain raised platform with one spotlight cone and a big brass round number plate floating in the light, no object that suggests a specific genre. Burgundy seat backs in the foreground.
```

**PORTADA OSCURA** (añadir al final para generar la versión del modo oscuro)

```text
Render it on a dark ground #140D10 instead of off-white, with the seat backs in burgundy #7A1631, the scene in brass #D9B04E and a few tiny details in #F4EDEF. Keep it flat, two inks plus light accents, no glow, no gradients.
```

---

## Variantes según el recinto

Tikka vende para teatros, pabellones, estadios y salas. El diseño es el mismo; cambia el tipo de mapa. Hay tres: **filas de asientos** (teatro, o un sector de estadio ya ampliado), **vista de sectores** (estadio, pabellón) y **zona general** (pista o sala de pie, prompt 05b).

**05e · Estadio: vista de sectores** (BASE + el bloque siguiente)

```text
SCREEN: stadium seat selection for "Derbi de la Ciudad", "Estadio Norte · dom 22 feb · 18:00", filter chips "2 entradas" and "hasta 60 €". A simple top-down overview of the stadium: a rounded rectangle labelled "CAMPO" in the centre surrounded by 16 sector blocks (four goal-end blocks of three on north and south, six side blocks east and west, four small corner blocks), each labelled with its sector code in condensed numerals ("N1", "E2", "SO"...). Sector colour shows its price band: brass "Lateral 48 €", teal "Fondo 35 €", indigo "Esquina 22 €". One sector "S2" is sold out and drawn hatched with the word "agotado" (state by pattern and text, not colour alone). Sector "E2" is selected with a thick burgundy outline and a small brass number plate. A legend row under the map. A white bottom sheet: "Grada lateral Este · sector E2", a card with a brass plate "E2", "Quedan 64 asientos", "desde 48 € · precio final · filas 8 a 24" and a full-width burgundy button "Elegir asientos en E2". Tapping the button leads to the seat-row view of that sector (prompt 05).
```

**05f · Sala o pabellón: pista de pie más gradas**

```text
SCREEN: seat selection for "Rock en el Pabellón", "Pabellón Norte · sáb 21 feb · 20:30". A simple top-down arena plan: a stage bar labelled "ESCENARIO" at the top, a large rounded floor area labelled "PISTA (de pie)" in teal, and two side stands "Grada Este" and "Grada Oeste" in brass made of sector blocks "E1", "E2", "O1", "O2". A segmented control above the plan: "Pista 35 €" | "Gradas 48 €". Under the plan, a card for the floor: "Pista · aforo limitado, sin asiento asignado · quedan 38 de 200" with an availability bar, a stepper with minus, "3" and plus, and a full-width burgundy button "Reservar 3 entradas".
```
