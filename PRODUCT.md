# Product

<!-- impeccable:product-schema 1 -->

## Platform

web

## Stack

React 19, TypeScript y Vite (decidido en el alcance, `docs/plan/01-alcance.md`). Móvil primero. Sin servicios de pago.

## Users

**Comprador** con cuenta, en el móvil y a veces en el escritorio. Llega de dos maneras que el diseño debe servir por igual: con prisa (apertura de venta, poco tiempo, cobertura irregular, un temporizador real de 10 minutos) o con calma (explora eventos, compara zonas y precios). Incluye personas con movilidad reducida que necesitan asientos accesibles y de acompañante, y personas que usan teclado o lector de pantalla.

**Organizador** (crea y envía a revisión sus propios eventos) y **Administrador** (aprueba o rechaza y concede el rol de organizador): usuarios de trabajo, en escritorio y también móvil.

## Product Purpose

Tikka vende entradas para eventos en recintos ficticios (teatro, pabellón, estadio pequeño). Existe para demostrar dos cosas: que no se vende dos veces la misma plaza bajo concurrencia (con una prueba de carga que lo mide) y que comprar es claro y accesible aun con poco tiempo. Es un proyecto de portfolio para puestos junior, con presupuesto 0 €. El éxito es poder comprar una entrada de principio a fin desde un móvil y también solo con teclado.

## Positioning

La compra está construida para que el comprador siempre sepa qué paso toca y cuánto tiempo queda: reserva de todas las plazas o ninguna, un único temporizador real (10 minutos, una ampliación de 5, congelado mientras responde la pasarela), recomendación de plazas que no aparta nada hasta confirmar, mapa en tiempo real y asientos accesibles y de acompañante como parte normal del flujo.

## Operating Context

- Cuentas de demo; login obligatorio antes de reservar.
- Flujo: inicio, catálogo, evento (fecha si hay varias, precios por zona, cuenta atrás de apertura), preferencias (presupuesto, cantidad, accesibilidad), mapa y recomendaciones, reserva con temporizador, pago simulado, mis entradas.
- Zonas numeradas (asiento concreto) y generales (aforo). Cada compra es de una sola zona.
- Límite por evento (4 por defecto), por cuenta y por tarjeta; una sola compra por cuenta y evento, y una reserva activa por cuenta.
- Pago simulado: éxito, rechazo (un único reintento por cuenta y evento) o sin respuesta.
- Avisos en tiempo real por SSE (disponibilidad del mapa, reserva caducada, resultado del pago).
- Roles de organizador y administrador con sus propias pantallas.
- Interfaz en español e inglés.

## Capabilities and Constraints

- La interfaz consume la API existente; los errores llegan como `ProblemDetail` con un `code` que el frontend traduce.
- El asiento accesible se declara al comprar y se acredita en la puerta; Tikka no guarda ningún documento.
- Terminología del dominio en `GLOSSARY.md` (por ejemplo: Reserva, no "carrito"; Entrada, no "ticket", en textos en español).
- Sin editor de recintos, sin cancelar eventos, sin reventa, sin email, sin pago real.
- Decisiones abiertas: código de la entrada solo texto o también QR; modo oscuro en la v1.

## Brand Commitments

Nombre: **Tikka**. Voz: cercana y clara (frases cortas, tuteo, sin jerga; los errores dicen qué pasó y cómo seguir). Debe distinguirse visualmente de Ticketmaster y de las plantillas genéricas de venta de entradas. No existe logotipo ni paleta todavía: se definen en esta fase con el usuario.

## Evidence on Hand

Eventos, recintos y cuentas son ficticios y salen de los scripts de carga (`load-test/seed.sql`) y de los datos de demo. No hay fotografías, logotipo, testimonios ni métricas reales: no se inventan.

## Product Principles

1. **Claridad bajo presión:** en todo momento se ve qué paso toca, cuánto tiempo queda y qué pasará al pulsar.
2. **Accesible de verdad:** teclado, lector de pantalla y estados que no dependen solo del color; los asientos accesibles y de acompañante son de primera clase.
3. **Honestidad:** precio final siempre visible, sin urgencia falsa ni patrones oscuros; el único temporizador es el real.
4. **Todo o nada:** nunca se promete algo que no se puede cumplir; si una plaza se pierde, se dice cuál y qué alternativas hay.

## Accessibility & Inclusion

Objetivo WCAG 2.2 AA (supuesto a partir del criterio de éxito del alcance; confirmar). Mapa usable con teclado y lector de pantalla, contraste mínimo 4,5:1, `prefers-reduced-motion`, avisos dinámicos anunciados a lectores de pantalla, español e inglés.
