# Fase 11 · Revisión de la v1

**Estado:** en revisión. Casos 1 a 54 aprobados y en verde (backend y frontend), PIT y k6 pasados. Pendiente: la revisión del usuario en local.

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

### Segunda pasada: recorrido completo con las tres cuentas (27-12-2026)

De más a menos grave. Todos tienen un test que falla sin el arreglo, salvo los marcados «visual».

| # | Fallo | Causa y arreglo |
|---|---|---|
| B9 | La disponibilidad del evento restaba a **cada** zona los asientos ocupados en **todas**: un evento podía salir agotado sin estarlo | `EventAvailability` usaba lo ocupado del evento entero. Ahora cuenta solo los asientos de la zona |
| B10 | Se podía seguir comprando con el evento empezado o terminado | No había cierre de venta. Ahora 409 `SALE_CLOSED` (primero desde `starts_at`; desde la tercera pasada, desde el cierre del turno), y «Venta cerrada» en la ficha |
| B11 | Casi nunca había recomendación | La web mandaba el presupuesto por entrada y la API espera el total |
| B12 | Al volver a entrar, el reloj de compra ya estaba empezado | La sesión seguía viva aunque no hubiera reserva. Ver «Sesión de compra» |
| B13 | La cuenta atrás dependía del reloj del dispositivo (mal ajustado, 7 o 13 minutos en vez de 10; de ahí también el «10:01») | La web usa la hora del servidor (cabecera `Date`) |
| B14 | Ningún recinto usaba su plano | El detalle del evento no traía el tipo de recinto, y los datos simulados de los tests sí |
| B15 | Un corte de red durante el pago dejaba «Procesando…» para siempre | La página dejaba de preguntar tras un error |
| B16 | Si ya habías comprado antes en el evento, un primer rechazo decía que habías perdido los asientos, y seguían reservados | La web miraba `attempt`, que cuenta también los pedidos pagados. Ahora pregunta por la reserva |
| B17 | La reserva que se está pagando salía con `NaN:NaN` y no aparecía en «Mis reservas» | Mientras se paga no tiene fecha de caducidad |
| B18 | Tras perder la conexión, el mapa se quedaba con asientos viejos; los números del plano no cambiaban en directo | Al reconectar se vuelve a pedir todo, y el plano escucha los cambios |
| B19 | Con una reserva en un evento, se ofrecía comprar más y la API lo rechazaba al final | La ficha ofrece terminar la reserva |
| B20 | Un presupuesto como `1e999999999` en la recomendación (pública) daba error 500 y podía bloquear el servidor | Solo se aceptan importes normales |
| B21 | «Algo ha fallado» al hacer una tercera reserva, repetir evento o llenar una zona | Faltaban cuatro mensajes de error |
| B22 | Al acabarse el tiempo mientras se reservaba, la web volvía al evento sin decir nada | Ahora avisa |
| B23 | Se podía entrar a los asientos pidiendo más entradas de las que quedan por persona | La cantidad se limita a lo que queda |
| B24 | En el móvil, el panel «Recomendado» tapaba el plano | Mientras se elige zona va debajo (visual) |
| B25 | Los botones del plano medían como el plano entero: el control por voz pulsaba en el centro | Cada botón ocupa su sección |
| B26 | El organizador sin permiso veía «Ir al catálogo» | Lleva al inicio de su rol |
| B27 | «Mis eventos» se cortaba en el móvil | Cada evento es una tarjeta (visual) |
| B28 | Un evento nuevo enviado directamente a revisión se quedaba en `/nuevo`: al recargar, formulario vacío | Pasa a su propia dirección |
| B29 | Límite por persona fuera de 1 a 10: error genérico | Lo dice junto al campo |
| B30 | «La venta abre en 239 horas» | Se cuenta en días |
| B31 | Un fallo de red en las preferencias decía que el evento no existe; con la sesión abierta, `/acceso` pedía entrar otra vez; «Reservar 1 asientos» | Textos y redirección corregidos |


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
- Recargar o moverse dentro de la compra mantiene la sesión, sin reiniciar el reloj.
- Volver a pulsar Comprar **sin tener una reserva** empieza otra vez con 10 minutos: no se retenía ninguna plaza. La web lo pide con `DELETE /api/events/{id}/checkout`, que no hace nada si hay una reserva viva o pagándose.
- La venta se cierra a la hora de cierre de su turno: desde entonces no se abre sesión ni se reserva (409 `SALE_CLOSED`). Una reserva hecha antes se puede terminar de pagar.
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

### Segunda pasada

25. El detalle público del evento trae el tipo de recinto.
26. En la demo, el estadio tiene dos anillos (12 y 16 secciones); cada sección es una zona con su precio.
27. Con las zonas de la demo, cada recinto usa su plano propio y nunca el genérico.
28. Cada sección muestra sus asientos libres; una agotada muestra 0 y no se puede elegir.
29. El estadio muestra el campo, no un escenario.
30. Salir de la compra: sin reserva termina la sesión y la siguiente dura 10 minutos; con reserva viva o pagándose no cambia nada (`LeaveCheckoutTests`, subagente ciego).
31. Cierre de venta (`SaleCloseTests`, subagente ciego); la regla definitiva es el caso 37.
32. La disponibilidad de una zona solo cuenta sus asientos (`ZoneByZoneAvailabilityTests`, subagente ciego).
33. Los fallos B11 a B31 (`PurchaseFlow.test.tsx`, `VenueShapes.test.tsx`, `Organizer.test.tsx`, `errors.test.ts`).

### Tercera pasada (aprobados el 28-12-2026)

Decisiones del usuario: la venta funciona por **turnos** de unas horas; si no se vende todo, se puede abrir otra vez la misma venta; el cierre lo pone el organizador; con una entrada vendida, el evento ya no se modifica; no se aprueba tarde; no hay eventos gratis; las entradas se separan en próximas y pasadas; portada de deporte genérica.

Concretado al programarlo (se puede cambiar en `SaleCalendar`): un turno dura **12 horas como máximo** y cierra al menos **1 hora antes** del evento.

**Turnos de venta** (reservas: subagente ciego)

34. Sin hora de cierre, el evento no se puede crear ni editar (400).
35. El cierre es posterior a la apertura y, como tarde, 1 hora antes del evento (400 `INVALID_DATES`). Justo 1 hora vale.
36. Un turno dura como máximo 12 horas (400 `SALE_TOO_LONG`). Justo 12 vale.
37. Desde el cierre no se abre sesión ni se reserva (409 `SALE_CLOSED`), aunque el evento no haya empezado.
38. Una reserva hecha antes del cierre se puede pagar después.
39. La ficha dice hasta cuándo se vende; el catálogo distingue «En venta», «Agotado» y «Venta cerrada».
40. El administrador ve apertura y cierre al revisar.
41. Migración V9: los eventos que ya existen cierran 12 horas después de abrir, o 1 hora antes del evento si llega antes.
42. Volver a abrir (`POST /api/organizer/events/{id}/reopen`): solo un evento aprobado, propio, con el turno terminado (409 `SALE_NOT_CLOSED`) y entradas por vender (409 `SOLD_OUT`). El turno nuevo cumple 35 y 36, abre en el futuro y a 1 hora o más de otro evento. No pasa otra vez por revisión.
43. Es la misma venta: lo vendido sigue vendido y el límite por persona cuenta lo comprado en turnos anteriores.

**Aprobar, cambiar y precios**

44. No se aprueba un evento cuya apertura ya pasó (409 `SALE_DATE_IN_PAST`); se puede rechazar.
45. Con una entrada vendida o pagándose no se edita nada, ni el nombre (409 `EVENT_HAS_SALES`). Volver a abrir la venta sí se puede. Con todos los pedidos fallidos, caducados o reembolsados vuelve a ser editable.
46. Un precio de 0 se rechaza (400). 0,01 vale.

**Mis entradas y resumen del organizador**

47. «Próximas» (la más cercana primero) y «Pasadas» (la más reciente primero). El apartado vacío no sale.
48. Cada evento muestra vendidas, aforo e ingresos, solo de pedidos pagados; arriba, los totales y cuántos eventos hay en cada estado. Cada organizador ve solo lo suyo.

**Recintos** (referencias M1 a M9)

49. Pabellón: gradas en U (13 y 17 secciones) y pista. 50. Teatro: platea delantera (3), trasera (5), anfiteatro (6) y galería (7). 51. Sala: pista y balcón (11). 52. Festival, nuevo: VIP, General y Familias, con «Barras y aseos» sin poder tocarse. 53. Plaza circular, nueva: dos anillos (12 y 18) y pista central.
54. Ninguna sección pisa a otra ni se sale del plano, y su número cae dentro. (Destapó que el césped del estadio pisaba las esquinas de la grada; corregido.)

**Demo:** las ventas duran horas, así que al arrancar con el perfil `demo` se vuelven a abrir las que se hayan cerrado. «Monólogos en la Sala Faro» se deja cerrada a propósito, para probar a reabrirla.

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

Segunda pasada:

- `Organizer.test.tsx`, `CatalogApiTests`, `DemoDataTests` y `RecommendationValidationTests`: solo casos nuevos.
- `SeatsPage.test.tsx`: «Reservar 1 asientos» pasa a «Reservar 1 asiento».
- `OrderPage.test.tsx`: tras el segundo rechazo, la API simulada responde que la reserva ya no existe, como la real.
- Los tests del frontend de `PurchaseFlow` se escribieron antes que el código, pero no se vieron en rojo a la primera porque Vitest no arrancaba con Node 20. Se comprobaron después rompiendo cada arreglo por separado: 20 roturas, 20 detectadas.

Tercera pasada (cambia la regla que comprueban):

- `SaleCloseTests`: mueve el cierre en vez del inicio del evento.
- `OrganizerEventCreationTests`: el precio 0 se aceptaba y ahora se rechaza.
- `DemoDataTests` y `VenueShapes.test.tsx`: zonas nuevas de teatro, pabellón y sala; se quita el caso de la grada de 20 × 25, que ya no existe.
- `TestFixtures`, `ManagementApiTest`, `fixtures.ts`, `Admin.test.tsx`, `Organizer.test.tsx`: los eventos de prueba llevan hora de cierre.

- `CheckoutSessionExpiryTests`: esperaba al final de la primera sesión; en una máquina lenta la reserva se hacía ya en otra y fallaba. Ahora espera al final de su propia reserva. Comprueba lo mismo.
- `IntegrationTest`: la limpieza entre tests reintenta si choca con la pasarela simulada, que sigue respondiendo de fondo.

## Verificación (28-12-2026)

- **Tests:** backend 885, frontend 160, lint y build. En la última batería completa del backend fallaron 2 por el entorno (ver abajo) y pasaron al repetir sus clases.
- **Reloj de WSL:** en esta máquina el reloj salta varios segundos adelante y atrás (medido: −1,3, +3,3 y +6,7 s en 40 s). Hace fallar de vez en cuando tests que miden tiempo, y en local puede mover la cuenta atrás. No es un fallo de la app.
- **PIT:** reservas (`ReservationService`, `ReservationController`, `RedisReservations`, `EventAvailability`, `EventAvailabilityController`) 102 de 112 mutantes muertos (91 %); reglas de venta (`SaleCalendar`, `EventSales`, `EventAuthoring`, `EventReview`, `CatalogController`) 96 de 102 (94 %). Quedan 16 sin detectar: casi todos valores de retorno internos o código que el grupo de tests lanzado no recorre. Destapó dos bloqueos sin test: reabrir dos ventas a la vez y editar mientras alguien compra (`ConcurrentSaleChangesTests`; sin los bloqueos, los dos fallan).
- **k6** (`./run.sh full crowd`, 1.000 compradores, dos copias): 693 plazas pagadas, 4.257 conflictos resueltos, reserva p95 276 ms, zona general 200 de 200, **ninguna invariante violada**, ningún pedido pendiente.
- **Navegador:** los seis recintos, en móvil claro y escritorio oscuro, sin desbordes.

## Para retomar

1. **Node 22.22 o superior** (Vitest no arranca con Node 20).
2. `docker compose up -d`. La demo solo se carga en una base sin recintos: con una base antigua, `docker compose down -v` (borra los datos locales).
3. `cd backend && ./mvnw spring-boot:run -Dspring-boot.run.profiles=demo` y `cd frontend && npm install && npm run dev`.
4. Revisar con las tres cuentas (`buyer@`, `organizer@`, `admin@tikka.test`, contraseña `demo-password`).

Queda por hacer antes de cerrar:

- [ ] Revisión visual del usuario y ajustes que salgan.

## Git recomendado

```bash
git add backend/src load-test/seed.sql
git commit -m "feat(sales): sell in short windows that the organizer can reopen"

git add frontend/src
git commit -m "feat(frontend): draw every venue, show sale windows and organizer sales"

git add docs DESIGN.md GLOSSARY.md
git commit -m "docs(phase-11): record the full review, sale windows and venues"
```

Los arreglos de la segunda pasada van dentro de los dos primeros commits: tocan los mismos ficheros y separarlos exigiría `git add -p`.
