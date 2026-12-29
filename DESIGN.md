---
name: Tikka
description: Venta de entradas clara y accesible, aun con poco tiempo.
colors:
  ground: "#F6F3F2"
  surface: "#FFFFFF"
  hairline: "#DDD3D6"
  ink: "#1A1215"
  ink-secondary: "#5E4F55"
  burgundy: "#7A1631"
  on-burgundy: "#FFFFFF"
  topbar: "#7A1631"
  brass: "#B8892B"
  teal: "#2E6F73"
  indigo: "#4A4E9C"
  selected: "#7A1631"
  error: "#C2410C"
  dark-ground: "#140D10"
  dark-surface: "#1E1418"
  dark-hairline: "#3A2830"
  dark-ink: "#F4EDEF"
  dark-ink-secondary: "#B9A9AF"
  dark-action: "#E26A87"
  dark-on-action: "#1A0E12"
  dark-topbar: "#3A1020"
  dark-brass: "#D9B04E"
  dark-teal: "#5BB5B8"
  dark-indigo: "#9EA3F0"
  dark-selected: "#F08FA8"
  dark-error: "#FF8F66"
typography:
  display:
    fontFamily: "Gloock, Georgia, serif"
    fontSize: "2rem"
    fontWeight: 400
    lineHeight: 1.1
    letterSpacing: "-0.01em"
  title:
    fontFamily: "Gloock, Georgia, serif"
    fontSize: "1.5rem"
    fontWeight: 400
    lineHeight: 1.15
  heading:
    fontFamily: "Atkinson Hyperlegible Next, system-ui, sans-serif"
    fontSize: "1.125rem"
    fontWeight: 700
    lineHeight: 1.3
  body:
    fontFamily: "Atkinson Hyperlegible Next, system-ui, sans-serif"
    fontSize: "1rem"
    fontWeight: 400
    lineHeight: 1.5
  small:
    fontFamily: "Atkinson Hyperlegible Next, system-ui, sans-serif"
    fontSize: "0.875rem"
    fontWeight: 400
    lineHeight: 1.45
  figure:
    fontFamily: "Atkinson Hyperlegible Next, system-ui, sans-serif"
    fontSize: "1.75rem"
    fontWeight: 700
    lineHeight: 1
    fontFeature: "tnum"
rounded:
  sm: "6px"
  md: "10px"
  lg: "14px"
  pill: "999px"
spacing:
  "1": "4px"
  "2": "8px"
  "3": "12px"
  "4": "16px"
  "5": "24px"
  "6": "32px"
  "7": "48px"
components:
  button-primary:
    backgroundColor: "{colors.burgundy}"
    textColor: "{colors.on-burgundy}"
    rounded: "{rounded.md}"
    height: "48px"
    padding: "0 20px"
  button-secondary:
    backgroundColor: "{colors.surface}"
    textColor: "{colors.ink}"
    rounded: "{rounded.md}"
    height: "48px"
  card:
    backgroundColor: "{colors.surface}"
    rounded: "{rounded.lg}"
    padding: "16px"
  topbar:
    backgroundColor: "{colors.topbar}"
    textColor: "{colors.on-burgundy}"
    height: "56px"
  input:
    backgroundColor: "{colors.surface}"
    textColor: "{colors.ink}"
    rounded: "{rounded.sm}"
    height: "48px"
---

# Design System: Tikka

## Overview

Una taquilla bien llevada: precisa, tranquila y cálida. La superficie es de modo **Operar** casi entera (comprar, reservar, pagar, revisar), así que la ambición se nota en la precisión y la contención; el catálogo y la página del evento (modo **Persuadir**) admiten la portada ilustrada y el título en Gloock.

Escena física: alguien en el móvil en una apertura de venta, a cualquier hora y con cualquier luz, con un temporizador real; por eso hay claro y oscuro desde la v1, siguiendo el sistema y con interruptor visible.

Tres rasgos, siempre los mismos, y todo lo demás estándar y plano:

1. **La butaca** de frente (respaldo, reposabrazos cortos, cojín) como átomo: asientos del mapa, selector de cantidad, estados vacíos.
   En el mapa, la sección gira hacia el escenario según su sitio en el recinto; letras y números se leen siempre rectos, y un plano pequeño dice qué sección es.
2. **La chapa de latón**: fila, asiento, sector, código de entrada y cifras de la cuenta atrás.
3. **La forma de entrada**: muesca a cada lado y perforación discontinua en tarjetas de evento, reserva y entrada.

Vale para teatros, pabellones, estadios y salas: nada exclusivo del teatro (sin telones).

Referencias visuales (inspiración, no especificación): `docs/references/`.

## Colors

Paleta **Telón**, estrategia de color *contenida*: neutros con matiz burdeos y un acento de marca; las tonalidades de zona hacen trabajo real (precio y zona). Los tokens `dark-*` son el modo oscuro, que no es el claro invertido: el fondo conserva el matiz burdeos y la acción pasa a rosa-burdeos con texto oscuro.

### Primary

- **burgundy:** marca, acción principal y elección. Nada más.

### Tertiary

- **brass / teal / indigo:** una tonalidad por zona, igual en mapa, precios y resumen. El latón también es la chapa.

### Neutral

- **ground, surface, hairline, ink, ink-secondary.**

### Named Rules

- **El estado nunca depende solo del color:** forma, icono o texto siempre acompañan.
- **El latón no es texto sobre claro** (no llega a 3:1); sí relleno, chapa y detalle.
- **El error es naranja rojizo** (`error`), nunca burdeos, para no confundirse con la elección.
- Todos los pares de texto cumplen 4,5:1 en los dos modos.

## Typography

**Gloock** solo para títulos de evento y encabezados grandes (serif de alto contraste, un solo grosor). **Atkinson Hyperlegible Next** para todo lo demás, con cifras tabulares donde se alinean (precios, tiempos, códigos). Fuentes alojadas en local con `@fontsource`.

### Hierarchy

- `display`: título de la página del evento y encabezados de página grandes.
- `title`: título de evento en tarjetas y diálogos importantes.
- `heading`: secciones y nombres en listas.
- `body` / `small`: texto, etiquetas, ayudas.
- `figure`: cuenta atrás y cifras de chapa (negrita tabular).

## Layout

Móvil primero (390 px); tableta 768 px y escritorio desde 1024 px son adaptaciones. Rejilla de 4/8 px (`spacing`). Contenido de lectura hasta ~65ch. En escritorio, el comprador usa columnas con un panel de resumen pegajoso; organizador y administrador, un rail de navegación lateral.

En móvil (< 768 px) hay barra inferior con los destinos del rol (comprador: Inicio, Eventos, Mis entradas; organizador: Mis eventos, Nuevo evento; administrador: Revisión, Organizadores, Control; visitante: Inicio, Eventos, Entrar). Se oculta durante la compra (preferencias, plano y reserva), que tiene su propia barra de acción. Toda pantalla que no es inicio lleva «Volver» arriba a la izquierda, como enlace a la pantalla anterior. Sin gestos obligatorios; cada pantalla tiene URL propia.

Plano del recinto: la zona se elige en un plano con la forma real del tipo de recinto (estadio con dos anillos y campo, vertical en móvil; pabellón en U con pista; teatro en abanico; sala con pista y balcón; festival con zonas de pie; plaza circular). Cada sección lleva escritas sus plazas libres y se rellena en proporción; su color es su precio (tres franjas). Agotada: gris, borde discontinuo y un 0. Las que el evento no vende se dibujan solo con un contorno tenue, sin poder tocarse. Siempre hay una vista de lista equivalente.

## Elevation & Depth

Plano: superficies separadas por la línea `hairline`, sin sombras, salvo lo que flota (diálogos, menús, avisos), que lleva una sombra suave con desplazamiento. Nunca borde y sombra a la vez.

## Shapes

Tarjetas `lg` (14 px), botones y campos `md`/`sm`, etiquetas `sm`, chapas y avatares circulares. La forma de entrada se recorta con máscara (muescas de 9 px) y su contorno con `drop-shadow` de 1 px.

## Components

- **Barra superior** burdeos (`topbar`) con la marca «tikka», cuya «i» lleva la chapa como punto.
- **Botón principal** burdeos de 48 px de alto; **secundario** con contorno; **texto** para acciones discretas. Foco visible con anillo de 2 px y desplazamiento.
- **Etiquetas de estado** con icono y texto (En venta, Abre en…, Agotado).
- **Cuenta atrás («fader»)**: cifras grandes y una barra cuya longitud es el tiempo restante, con marca a los 2 min.
- **Asiento**: icono de butaca; libre = contorno; ocupado = relleno tinta; elegido = burdeos con chapa; accesible = símbolo de silla de ruedas; acompañante = más.
- **Diálogos y desplegables** nativos (`<dialog>`, `popover`).
- **Avisos** en una región `aria-live`.

## Do's and Don'ts

- Haz que en cada pantalla se vea qué paso toca, cuánto tiempo queda y qué pasará al pulsar.
- Muestra el precio final siempre.
- Usa la butaca, la chapa y la entrada; nada más ornamental.
- No uses urgencia falsa, rojo de alarma ni parpadeos; el único temporizador es el real.
- No uses cabecera azul con foto, degradados, cristal ni sombras duras.
- No pongas etiquetas encima de los títulos ni numeración decorativa.
- Respeta `prefers-reduced-motion`.
