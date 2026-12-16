# Fase 2 · Dejarlo por escrito

**Estado:** terminada el 16 de diciembre de 2026.

## Qué se hizo

- [Glosario](../../GLOSSARY.md) del dominio, con el nombre de cada término en el código.
- [Seis ADRs](../adr/) con las decisiones técnicas importantes, sus pros y sus contras.
- [Alcance](../plan/01-alcance.md): qué entra, qué no y criterios de éxito de la v1.
- [Arquitectura](../plan/02-arquitectura.md): piezas, modelo de datos, flujo de compra, dos compradores a por el mismo asiento, estados y recorrido de pantallas.
- [Riesgos](../plan/03-riesgos.md): pre-mortem y preguntas abiertas.

## Qué se decidió durante la fase

- Las plazas se anotan en PostgreSQL antes de cobrar.
- Al reconstruir Redis se cargan las plazas vendidas y las pendientes de pago.
- El temporizador se congela mientras responde la pasarela, con un máximo de 2 minutos.
- Si el cobro se rechaza, se vuelve a la reserva con el tiempo que quedaba (mínimo 2 minutos), con un único reintento por cuenta y evento.
- Habrá asientos accesibles para personas con movilidad reducida, con acompañante contiguo opcional y acreditación en la puerta.
- Tras dos cobros rechazados se liberan las plazas. Desde la v1.1, se vuelve al final de la cola.
- Hasta 2 reservas activas por cuenta, en eventos distintos, y aperturas de venta separadas al menos 1 hora.
- Tres roles: comprador, organizador y administrador. Los eventos los aprueba un administrador.

## Qué queda abierto

Nada.

## Git recomendado

Después del commit de la [fase 1](fase-1.md), desde `~/tikka`:

```bash
git add GLOSSARY.md
git commit -m "docs: add domain glossary"

git add docs/adr
git commit -m "docs: add architecture decision records"

git add docs/plan
git commit -m "docs: add scope, architecture and risks"

git add docs/fases/fase-2.md
git commit -m "docs: add phase 2 summary"
```

Al terminar, `git status` debería salir limpio.
