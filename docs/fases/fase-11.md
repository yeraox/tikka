# Fase 11 · Revisión de la v1

**Estado:** en revisión. Casos 1 a 24 aprobados y en verde (backend y frontend). Pendiente: PIT, k6 y la revisión del usuario en local.

Revisión de todo lo que se ve en la app con los datos de demo: fallos, permisos por rol, navegación y personalidad de las pantallas. La antigua fase 11 (cierre de la v1) pasa a ser la 12, y las siguientes se desplazan también una posición.

## Fallos encontrados

| # | Fallo | Dónde | Causa |
|---|---|---|---|
| B1 | Quien ya compró el máximo de entradas puede volver a entrar a comprar | frontend | Al revisarlo, el backend ya rechazaba la reserva (`reserve.lua` suma lo comprado). El fallo era del frontend: no conocía el límite ni lo comprado y dejaba entrar. Ahora el detalle trae `purchaseLimit` y `GET /api/me/events/{id}/purchase` dice lo comprado, lo retenido y lo que queda. |
| B2 | Un organizador o un administrador puede reservar y pagar | backend (seguridad) y frontend | `SecurityConfig` solo exige sesión en reservas, pedidos y entradas, sin mirar el rol. |
| B3 | El organizador ve y compra en el catálogo público | frontend | La navegación no distingue roles: todos ven Eventos y Comprar. |
| B4 | Los asientos recomendados no se marcan en el mapa | frontend | El mapa solo pinta la selección hecha a mano. |
| B5 | Un derbi vende entradas de césped | datos de demo | `DemoData` pone la zona general «Césped» en el partido. |
| B6 | El límite de compra que usa el frontend es siempre 4 | backend y frontend | El detalle público no trae `purchaseLimit`. |
| B7 | El catálogo hace una petición por evento y por zona | backend y frontend | No hay endpoint con recinto, precio mínimo y disponibilidad (fase 10). |
| B8 | Las entradas se agrupan por evento, no por compra | frontend | `TicketsPage` agrupa por `eventId`; cada entrada ya trae `orderId`. |

Antes de cerrar la fase se recorre la app entera con las tres cuentas, en el móvil y en el ordenador, y lo que aparezca se añade aquí.

## Qué se hace

### Backend

1. **Solo el comprador compra** (B2): reservas, pedidos, entradas y `/api/me/stream` exigen el rol `BUYER`. Los demás roles reciben 403 `ProblemDetail`.
2. **Límite al reservar** (B1): ya existía en `reserve.lua`; los casos 3 a 5 lo fijan con tests. Se añade el endpoint de compra del comprador (caso 7).
3. **Datos de compra del evento para el comprador**: el detalle público trae `purchaseLimit` (B6), y un endpoint nuevo devuelve cuántas entradas lleva compradas o reservadas la sesión en ese evento.
4. **Catálogo en una sola petición** (B7): `GET /api/events` trae recinto, tipo de recinto, precio mínimo, categoría y estado de venta (en venta, abre pronto, agotado). Así se puede filtrar por tipo de recinto y por categoría.
5. **Disponibilidad de todo el evento** en una petición, para el plano del recinto.
6. **Recintos de demo realistas** (B5): estadio con tribunas y fondos por secciones y sin césped en el fútbol; pabellón en U con pista solo para conciertos; teatro en abanico con platea, anfiteatro y palcos. Cada sección es una `Zone`, sin cambiar el modelo. Necesita un tipo de recinto (`STADIUM`, `ARENA`, `THEATRE`, `CLUB`) en `venue`, con migración `V8`.

Las reglas de reservas y pagos aplican a los puntos 1 a 3: los tests los escribe un subagente que solo ve la especificación y la interfaz pública, mutation testing con PIT, y la prueba de k6 vuelve a comprobar los invariantes.

### Frontend

1. **Inicio por rol** (B3):
   - Comprador: catálogo con filtros.
   - Organizador: sus eventos, con resumen de estados y ventas, y el botón Crear evento.
   - Administrador: la cola de revisión y los organizadores.
   - El organizador y el administrador no ven el catálogo ni los botones de compra. Las rutas de compra les responden 403.
2. **Catálogo**:
   - Ocupa todo el ancho, con dos eventos por fila en el ordenador.
   - Tarjetas con más personalidad: portada, recinto, precio desde y estado.
   - Filtros por categoría, tipo de recinto y fecha, y búsqueda integrada en esa barra.
3. **Compra**:
   - Plano del recinto con su forma real: se elige la zona tocándola en el plano, y luego sus asientos. Hay una vista Lista para teclado y lector de pantalla.
   - Los asientos recomendados se marcan en el mapa (B4).
   - Antes de reservar se ve cuánto durará la reserva y qué pasa al pulsar (ver decisión D3).
   - Si ya se tienen todas las entradas del límite, no se entra a comprar (B1).
4. **Mis entradas**:
   - Ocupa todo el ancho y las entradas se agrupan por compra (B8).
   - En cada compra se ven el evento, la fecha y sus asientos juntos, y se puede abrir cada entrada con su QR.
5. **Navegación**:
   - Botón Volver en cada pantalla que no sea de inicio.
   - Botones que dicen lo que hacen («Reservar 2 asientos», «Pagar 116 €»).
   - Navegación pensada para el pulgar en el móvil (ver decisión D2).
   - Se corrigen las roturas del responsive en 390 px.

## Decisiones tomadas

- **D1.** El organizador y el administrador no ven el catálogo ni pueden comprar en la interfaz. La API pública sigue abierta para visitantes sin sesión.
- **D2. Barra inferior por rol en el móvil**, con 3 o 4 destinos, y Volver arriba en cada pantalla que no es de inicio. Se cambia la regla de `DESIGN.md` que la prohibía.
- **D3. Los 10 minutos empiezan al entrar a comprar**, no al reservar: desde que se entra se están usando recursos de la app. Ver «Sesión de compra».
- **D4.** Se mantiene la dirección visual (Telón, Gloock, butaca, chapa y forma de entrada), con más presencia.
- **Prioridad:** que cada recinto se vea bien en el frontend es lo más importante de la fase.

## Sesión de compra (D3)

Reabrir una sesión caducada no exige esperar: se abre otra al momento. Lo resolverá la cola de la fase 13, que manda al final a quien vuelve.

- Al pulsar Comprar se abre una sesión de compra de 10 minutos para ese evento y esa cuenta (solo compradores).
- Volver a entrar al mismo evento devuelve la misma sesión, sin reiniciar el reloj.
- La reserva hecha dentro de la sesión caduca cuando acaba la sesión. Ampliar una vez suma 5 minutos a las dos.
- Al caducar, se liberan las plazas retenidas y se puede abrir otra sesión.
- Vive en Redis, como las reservas. PostgreSQL no cambia.
- Las reglas de reservas y pagos aplican: subagente ciego para los tests, PIT y k6.

## Casos a probar

### Backend (Testcontainers por HTTP)

1. Un organizador que intenta reservar recibe 403; un administrador, también.
2. Un organizador no puede pagar, ni ver «mis reservas» ni «mis entradas»: 403.
3. Un comprador que ya ha pagado el máximo de entradas de un evento no puede reservar más: 409 `PURCHASE_LIMIT_EXCEEDED`, y el asiento sigue libre para los demás.
4. Si tiene un pedido pendiente que con la nueva reserva pasaría del límite, también se rechaza.
5. Con entradas por debajo del límite, puede reservar exactamente las que le quedan, y una más se rechaza.
6. El detalle público del evento trae el límite de compra.
7. El comprador consulta cuántas entradas lleva en un evento (compradas y reservadas); sin sesión, 401.
8. El catálogo devuelve en cada evento el recinto, el tipo de recinto, el precio mínimo y el estado de venta, en una sola petición; un evento sin plazas sale agotado.
9. La disponibilidad de todo el evento devuelve las plazas libres de cada zona.
10. Los datos de demo: un partido de fútbol no tiene zonas generales y cada recinto tiene su tipo.

### Sesión de compra (backend)

19. Al entrar a comprar se abre una sesión de 10 minutos y se devuelve su hora de fin; entrar otra vez en el mismo evento devuelve la misma hora.
20. Una reserva hecha dentro de la sesión caduca a la hora de fin de la sesión, no 10 minutos después de reservar.
21. Reservar sin sesión o con la sesión caducada se rechaza con 409 `CHECKOUT_EXPIRED`, sin retener plazas.
22. Ampliar una vez suma 5 minutos a la sesión y a la reserva; una segunda ampliación se rechaza.
23. Cuando caduca la sesión se liberan las plazas de su reserva y se puede abrir una sesión nueva.
24. Solo un comprador puede abrir sesión: un organizador o un administrador reciben 403.

### Frontend (Testing Library y MSW)

11. Inicio por rol: el comprador entra al catálogo; el organizador, a sus eventos; el administrador, a la revisión. El organizador y el administrador no ven Comprar ni el catálogo, y `/eventos/:id/preferencias` les responde 403.
12. Catálogo: filtrar por categoría y por tipo de recinto muestra solo los eventos que encajan, con un estado vacío y un botón para quitar los filtros.
13. Evento ya completo para el comprador: en lugar de Comprar dice «Ya tienes tus 4 entradas» y enlaza a Mis entradas; con algunas compradas, deja elegir solo las que quedan.
14. Plano: tocar una zona del plano abre sus asientos; la vista Lista ofrece las mismas zonas con plazas libres y se maneja con teclado.
15. Los asientos recomendados se ven marcados en el mapa y se anuncian como «recomendado».
16. Mis entradas agrupa por compra: dos entradas compradas juntas salen en el mismo bloque, con el evento y sus asientos.
17. Cada pantalla que no es de inicio tiene un Volver que lleva al paso anterior.
18. La cuenta atrás de la sesión se ve desde que se entra a comprar (preferencias, mapa, reserva y pago); al llegar a cero, avisa y vuelve al evento.

## Hecho

- Backend: módulo nuevo `storefront` (catálogo en una petición, sin ciclo catálogo↔reservas), `EventAvailability`, sesión de compra (`checkout.lua`), reglas de solo comprador en `SecurityConfig`, tipo de recinto (V8) y demo con recintos reales (el derbi no vende el césped).
- El catálogo sigue respondiendo sin Redis: si no puede leer la ocupación, muestra el evento en venta y la reserva dice la verdad.
- Frontend: inicio por rol y barra inferior en móvil (oculta durante la compra), «Volver» en cada pantalla, catálogo a ancho completo con filtros, plano del recinto con forma real (`lib/venuePlans.ts`) y vista de lista, asientos recomendados marcados, reloj de la sesión desde las preferencias, entradas agrupadas por compra.
- `DESIGN.md`: se permite la barra inferior y se describe el plano.

### Tests existentes que han cambiado

- `BookingApiTest.reserveRequest` abre la sesión de compra antes de reservar, como hace la tienda; helpers nuevos `checkout`, `reserveWithoutCheckout`, `purchaseStatus`, `newAccountWithRole`.
- `TwoCopiesTests.reserveInCopyTwo` y `ReviewCycleTests` abren la sesión antes de reservar.
- `ModularityTests`: se añade el módulo `storefront`.
- `DemoDataTests`: la zona «Gradas» ya no existe; el test pasa a «Lateral Este» (20×25, el mismo tamaño).
- `SeatsPage.test.tsx`: antes de elegir asientos se toca la zona en el plano (la zona ya no se elige con pestañas).
- `CatalogPage.test.tsx` y `test/fixtures.ts`: los datos simulados siguen el nuevo `GET /api/events`.

## Para retomar

Estado al 27-12-2026: batería completa del backend en verde (778 tests, 0 fallos) y frontend en verde (86 tests, lint y build). En otro dispositivo, tras el `git pull`:

1. `docker compose up -d`. Si la base de datos ya tenía la demo antigua, `docker compose down -v` (borra los datos locales), porque la demo solo se carga sin recintos.
2. `cd backend && ./mvnw spring-boot:run -Dspring-boot.run.profiles=demo` y `cd frontend && npm install && npm run dev`.
3. Revisar en local con las tres cuentas (`buyer@`, `organizer@`, `admin@tikka.test`, contraseña `demo-password`), en móvil y escritorio.

Queda por hacer antes de cerrar:

- [ ] PIT sobre `ReservationService`, `ReservationController`, `RedisReservations`, `EventAvailability` y `EventAvailabilityController` (se lanzó y no se llegó a leer el resultado).
- [ ] k6 con `load-test/sale.js` (ya abre la sesión de compra) y la comprobación de invariantes en la base de datos.
- [ ] Revisión visual del usuario y ajustes que salgan.
- [ ] Recorrer la app con las tres cuentas buscando más fallos.

## Git recomendado

El código de esta fase entró en los commits de la fase 10 (`git add` por carpetas), con mensajes de la fase 10. Solo quedan:

```bash
git add load-test/sale.js
git commit -m "test(load): open the purchase session before reserving"

git add docs/fases/fase-10.md docs/fases/fase-11.md
git commit -m "docs(phase-11): record the v1 review and resume notes"
```

Al cerrar la fase se añadirán aquí los commits de lo que falte (PIT, k6 y ajustes de la revisión).
