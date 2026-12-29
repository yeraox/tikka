# Fase 11 · Revisión de la v1

**Estado:** seis pasadas hechas. En curso, la séptima: [lo siguiente a hacer](#séptima-pasada-lo-siguiente-a-hacer).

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

### Quinta pasada: intentar romperla (28-12-2026)

Casos límite y flujos raros, sin uso normal: direcciones escritas a mano, dos pestañas, cortes de red, relojes de otro país, datos mal hechos y carreras mezcladas. Backend real con dos copias, navegador a 320, 390 y 1280 px. Todo lo encontrado está arreglado y con un test que se vio fallar, salvo F11 (CSS, comprobado en el navegador).

**Web**

| # | Fallo | Arreglo |
|---|---|---|
| F1 | Si llegaban dos cambios de asientos a la vez, el mapa perdía uno: un asiento ocupado seguía libre en pantalla. También se perdía el que llegaba mientras cargaba la zona | Los cambios se aplican uno sobre otro (`useQuery.change`) y, si había una carga en curso, se repite |
| F2 | Si el servidor rechazaba el directo (429 o 503), el mapa se quedaba «sin conexión» para siempre | Se reintenta cada 5 s y al volver la red |
| F3 | Si se perdía la respuesta del pago, seguía el formulario de la tarjeta aunque el pago estuviera en marcha | Se vuelve a preguntar por la reserva y se ve el pago en curso |
| F4 | Recargar mientras se pagaba acababa en «esta reserva ya no existe», sin salida | Enlaces a las entradas y al catálogo |
| F5 | La declaración de accesibilidad hecha para un asiento valía para otro distinto | Se pide otra vez al cambiar de asientos |
| F6 | Con la compra ya hecha en otra pestaña, el mapa solo daba un error | Vuelve al evento, que lleva a esa compra |
| F7 | `?cantidad=2.5`, `Infinity` o `presupuesto=-5` dejaban la pantalla sin poder reservar; el campo de cantidad admitía decimales | Se corrigen al leerlos |
| F8 | Cerrar sesión sin red decía que estaba cerrada, y la sesión seguía abierta | Lo avisa y sigue dentro |
| F9 | Cerrar sesión desde un pedido dejaba su dirección puesta: la siguiente persona entraba en él. También se quedaban los avisos personales | Primero va al inicio; los avisos se borran |
| F10 | Al entrar con otra cuenta en otra pestaña, la primera seguía mostrando a la persona anterior y sus entradas | Se comprueba quién es al volver a la pestaña |
| F11 | Un nombre de evento largo sin espacios desbordaba el catálogo de **todos** y sacaba de la pantalla la lista del organizador | Los nombres se parten |
| F12 | Una respuesta que no es JSON (502 del proxy), una página que falla al dibujarse o el almacenamiento bloqueado daban la pantalla de error de la librería o un mensaje sin sentido | Error propio con «Reintentar» |
| F13 | Con el servidor caído, mandaba a escribir la contraseña | «Reintentar», sin salir de la página |
| F14 | El catálogo decía «Abre en 5 h» de una venta que abre dentro de 10 días | Da la fecha |
| F15 | Buscar «jardin» no encontraba «jardín» | La búsqueda ignora los acentos |
| F16 | Las horas del formulario eran las del ordenador del organizador, no las de Madrid que se ven en el resto de la web | `venueTime.ts`, probado con los dos cambios de hora del año |
| F17 | Un evento aprobado cuya hora tenía segundos no se podía editar: el formulario los perdía | Una hora que no se toca vuelve como vino |
| F18 | Precios como `1e3`, `0x10` o `12.345` se cambiaban sin avisar; aforos o nombres demasiado largos daban un error sin decir dónde | Mensaje en su campo |
| F19 | Si un evento nuevo se creaba pero no se podía enviar a revisión, la pantalla seguía en «nuevo»: al recargar se perdía de vista | Va a la página del evento y dice por qué |
| F20 | Si otro administrador decidía antes, el evento seguía en la cola | La cola se actualiza y lo dice |
| F21 | Entrar con una cuenta de otro tipo llevaba a «no tienes permiso»; `/eventos/abc` decía «algo ha fallado» | A su inicio; «no encontramos esta página» |

**Backend**

| # | Fallo | Arreglo |
|---|---|---|
| F22 | `quantity: 2.9` reservaba 2 (y lo mismo en zonas, asientos y límite) | 400: los decimales no se recortan |
| F23 | Cerrar sesión con otra petición a medias daba un 500, y ensuciaba el log con trazas al terminar un directo | 401 `AUTHENTICATION_REQUIRED` |
| F24 | Un formulario con ficheros mal hecho daba un 500 | 415: la API no admite ficheros |
| F25 | Se podían crear eventos con un nombre invisible, con saltos de línea o con marcas que giran el texto de alrededor | 400 (`ReadableText`), también en el motivo de rechazo |
| F26 | Los errores 404, 405 y 415 del framework no llevaban `code` | Ya lo llevan |
| F27 | A quien se hacía organizador con la sesión abierta le salía su pantalla nueva, pero todo le daba 403 | La sesión toma el papel nuevo |
| F28 | En la demo, dos ventas quedaban a 29 min 59,96 s, no a 30 | Una sola hora de partida, sin segundos |

**Atacado sin encontrar fallo:** 30 cuentas reservando, pagando, ampliando y soltando a la vez (nunca dos reservas vivas ni dos compras); la misma compra en dos pestañas con los dos pagos a la vez; la venta que se cierra con gente dentro (quien tiene reserva puede pagar, nadie más entra); aprobar, rechazar y editar el mismo evento a la vez, 20 veces; 12 registros con el mismo correo; cookies viejas o rotas; pedidos de otra persona; doble clic y Enter repetido.

**Sin probar:** Safari y Firefox, lector de pantalla real y móviles físicos.

**Dudas:** ver «Dudas resueltas».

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

### Cuarta pasada (aprobada el 28-12-2026)

Sale de una auditoría con pruebas reales y de tres decisiones del usuario. Donde choque con los casos 5, 13, 17, 36, 42 y 43, **manda esta pasada**.

**Decisiones del usuario**

- **Una sola compra por cuenta y evento**, de 1 al límite de entradas. Después, ninguna más.
- **Ventas de 2 horas como máximo**, nunca dos a la vez en toda la plataforma y con 30 minutos entre el cierre de una y la apertura de otra. Desaparece «Mis reservas»: la reserva sigue existiendo, pero solo hay una activa por cuenta.
- **Las recomendaciones no cruzan pasillos.** A mano sí se puede.
- El límite por tarjeta no cambia: suma lo comprado por todas las cuentas.

**Compra única** (reservas y pagos: subagente ciego)

«Haber comprado» es tener en el evento un pedido `PAID` o `PENDING`. Los `FAILED`, `EXPIRED` y `REFUNDED` no cuentan.

55. Tras comprar 1 entrada con límite 4, reservar otra da 409 `ALREADY_PURCHASED_IN_EVENT` y no aparta nada.
56. Tampoco se puede en otra zona del mismo evento.
57. Tras comprar, `POST /api/events/{id}/checkout` da 409 `ALREADY_PURCHASED_IN_EVENT`.
58. Con un pago en curso no se abre sesión (409 `ALREADY_PURCHASED_IN_EVENT`) ni se reserva (409; `ALREADY_RESERVED_IN_EVENT` si la reserva que se paga sigue viva).
59. Tras un pago rechazado, caducado o reembolsado, sí se puede comprar, hasta el límite entero.
60. Haber comprado en un evento no impide comprar en otro.
61. Con la venta reabierta, quien ya compró sigue sin poder.
62. `GET /api/me/events/{id}/purchase`: con algo comprado, `remaining` es 0; sin comprar, es el límite menos lo reservado.
63. PostgreSQL rechaza un segundo pedido `PENDING` o `PAID` de la misma cuenta y evento. Pagar una reserva en ese caso da 409 `ALREADY_PURCHASED_IN_EVENT`, sin pedido nuevo, y sus plazas quedan libres.
64. Web: con 1 entrada comprada, la ficha dice «Ya has comprado en este evento», enlaza a Mis entradas y no ofrece comprar.
65. Web: las URL directas de preferencias y plazas devuelven al evento.

**Ventas de 2 horas** (subagente ciego en el backend)

66. Un turno de 2 horas justas vale; con 1 minuto más, 400 `SALE_TOO_LONG`.
67. No se aprueba un evento cuya venta coincida con la de otro aprobado o quede a menos de 30 minutos de ella, antes o después (409 `SALE_OPENING_TOO_CLOSE`, con `conflictingEventId`). Con 30 minutos justos, sí.
68. Lo mismo al reabrir una venta.
69. Lo mismo al cambiar el cierre de un evento aprobado.
70. Dos aprobaciones a la vez de ventas que coinciden: solo entra una.
71. Con una reserva activa en un evento, reservar en otro da 409 `TOO_MANY_ACTIVE_RESERVATIONS`.
72. PostgreSQL rechaza dos eventos aprobados con ventas que coincidan.
73. Web: «Mis reservas» no está en el menú y `/reservas` lleva al inicio.
74. Web: con una compra a medias, la franja y la ficha enlazan directamente a ella.
75. Web: el formulario del organizador avisa si la venta pasa de 2 horas.

**Pasillos**

Cada asiento tiene un bloque (`block`, desde 1): los de una fila con el mismo bloque no tienen pasillo en medio.

76. Fila de 12 con pasillo entre el 6 y el 7: para 2 personas nunca se proponen el 6 y el 7.
77. Para 3 y 4 personas, todos quedan al mismo lado.
78. Si solo quedan libres el 6 y el 7, no se proponen juntos.
79. Si el grupo no cabe en ningún bloque de una fila, se propone otra fila o zona donde quepa.
80. Una fila sin pasillo funciona como antes.
81. Un accesible y su acompañante separados por un pasillo no se proponen juntos.
82. `GET /api/events/{id}/zones/{zoneId}/seats` trae el `block` de cada asiento.
83. Demo: cada accesible y su acompañante están en el mismo bloque.
84. Web: el mapa pinta el pasillo donde cambia el bloque.

**Fallos de la auditoría** (todos reproducidos)

| # | Fallo | Caso |
|---|---|---|
| B32 | Una persona puede ocupar todas las conexiones en directo, y sin directo no se puede reservar | 85. Una IP que llega a su tope (429 `TOO_MANY_STREAMS`) no impide conectar a otra. 86. Web: sin directo, se puede reservar |
| B33 | Un aforo enorme deja al organizador sin panel | 87. Un aforo por encima de 100.000 da 400 y no crea el evento |
| B34 | Con Redis caído, el catálogo falla a quien tiene sesión | 88. Con Redis caído y sesión abierta, el catálogo da 200 y el resto 503 |
| B35 | Los errores internos llegan como 401 a quien no tiene sesión | 89. Un error interno sin sesión da 500 con `code` |
| B36 | Si falla la carga de una zona, no se avisa | 90. Web: aparecen el error y «Reintentar» |
| B37 | Las plazas de una zona general no se actualizan en directo | 91. Web: al reservar otra persona, baja el número |
| B38 | Registrarse con una contraseña de más de 72 bytes dice «sesión caducada» | 92. Da 400 |
| B39 | Un email de más de 254 caracteres dice «ya registrado» | 93. Da 400 |
| B40 | Dan 500 un nombre con carácter nulo, fechas enormes o 70.000 asientos | 94. Cada uno da 400 |
| B41 | `?volver=/\otro.com` deja la pantalla rota | 95. Web: ese valor lleva al inicio |
| B42 | «Mis entradas» no dice la zona | 96. Web: dos compras con la misma fila y asientos en zonas distintas se distinguen |

Pasan a la fase 12 (obligatorias antes de publicar): claves por defecto, límite de intentos de login y cookie `Secure` tras un proxy.

## Hecho

- Backend: módulo nuevo `storefront` (catálogo en una petición, sin ciclo catálogo↔reservas), `EventAvailability`, sesión de compra (`checkout.lua`), reglas de solo comprador en `SecurityConfig`, tipo de recinto (V8) y demo con recintos reales (el derbi no vende el césped).
- El catálogo sigue respondiendo sin Redis: si no puede leer la ocupación, muestra el evento en venta y la reserva dice la verdad.
- Frontend: inicio por rol y barra inferior en móvil (oculta durante la compra), «Volver» en cada pantalla, catálogo a ancho completo con filtros, plano del recinto con forma real (`lib/venuePlans.ts`) y vista de lista, asientos recomendados marcados, reloj de la sesión desde las preferencias, entradas agrupadas por compra.
- `DESIGN.md`: se permite la barra inferior y se describe el plano.

Cuarta pasada:

- **Compra única:** `reserve.lua` y `ReservationService` la comprueban al entrar y al reservar; `V10` la asegura en PostgreSQL con un índice único.
- **Una venta a la vez:** `SaleCalendar` (2 horas, 30 minutos entre ventas) al aprobar, al reabrir y al alargar el cierre. `V12` acorta las ventas que ya existan y pone una restricción de exclusión.
- **Pasillos:** `V11` añade `seat.block`. En las filas que ya existían, el pasillo queda donde lo pintaba el mapa, sin separar a un accesible de su acompañante.
- **Auditoría:** `FailureFilter` sustituye a `RedisOutageFilter`: todo lo que nadie trata sale como `ProblemDetail`, y el catálogo se lee sin sesión. Tope de 100 conexiones en directo por IP (`tikka.realtime.max-streams-per-address`); detrás de un proxy, la IP llega en `X-Forwarded-For`.
- **Demo:** solo hay una venta abierta («Noches de verano») y las demás van detrás, cada dos horas y media. Al arrancar otro día, las cerradas ocupan los siguientes huecos libres.
- **Web:** fuera «Mis reservas»; la compra a medias se retoma desde la franja o la ficha.
- **k6:** un solo evento con asientos y pista, y una compra por comprador. `check-invariants.sql` busca además cuentas con dos compras.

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

Cuarta pasada (cambian las reglas que comprobaban):

- `TestFixtures` y `BookingApiTest`: los eventos de prueba tenían ventas de un mes que coincidían. Ahora duran 2 horas y se turnan: cuando un comprador entra en un evento que esperaba, le toca a él.
- **Compra única:** `PaymentRulesTests`, `PayingReservationTests`, `PurchaseLimitAtReservationTests`, `PurchaseWhilePayingTests`, `LeaveCheckoutTests`, `ReopenSaleTests`: una cuenta volvía a comprar en el mismo evento. `ZoneByZoneAvailabilityTests`, `SalesSummaryTests` e `InvariantsCheckTests`: solo la preparación, con otros compradores.
- **2 horas y 30 minutos:** `AdminReviewTests`, `ConcurrentApprovalTests`, `ReopenSaleTests`, `ConcurrentSaleChangesTests`, `OrganizerEventCreationTests`, `OrganizerEditTests`, `LockedBySalesTests`, `DemoDataTests`, `CatalogListTests`.
- **Una reserva activa:** `PurchaseRulesTests` (se borra `aBuyerCanHoldReservationsInTwoDifferentEvents`, que pedía lo contrario), `ReservationExpiryTests`, `ReservationLifecycleTests`, `SaleCloseTests`, `MapStreamTests`, `MyStreamExpiryTests`, `DeclinedPaymentTests`.
- **Web:** `PurchaseLimit`, `PurchaseFlow`, `SaleWindows`, `TicketsByOrder`, `AccessPage`, `TicketsPages` (se borran los dos tests de «Mis reservas»), `Organizer`, `errors` y `fixtures.ts`.

Quinta pasada: ninguno cambia lo que comprobaba. `AdminReviewTests` prueba además un motivo de rechazo invisible.

## Verificación (28-12-2026)

- **Tests:** backend 1.007 (996 en la última batería completa y 11 añadidos después, con sus paquetes repetidos), frontend 239, todos en verde; tipos, lint y build limpios.
- **Reloj de WSL:** en esta máquina el reloj salta varios segundos adelante y atrás (medido: −1,3, +3,3 y +6,7 s en 40 s). Hace fallar de vez en cuando tests que miden tiempo, y en local puede mover la cuenta atrás. No es un fallo de la app.
- **PIT:** reservas (`ReservationService`, `ReservationController`, `RedisReservations`, `EventAvailability`, `EventAvailabilityController`) 102 de 112 mutantes muertos (91 %); reglas de venta (`SaleCalendar`, `EventSales`, `EventAuthoring`, `EventReview`, `CatalogController`) 96 de 102 (94 %). Quedan 16 sin detectar: casi todos valores de retorno internos o código que el grupo de tests lanzado no recorre. Destapó dos bloqueos sin test: reabrir dos ventas a la vez y editar mientras alguien compra (`ConcurrentSaleChangesTests`; sin los bloqueos, los dos fallan).
- **PIT tras la quinta pasada:** ventas, recomendación y revisión 173 de 183 (95 %); `ReservationService` y `AvailabilityController` 65 de 77 (84 %); `OrderService`, `FailureFilter` y `AuthController` 108 de 128 (84 %). Lo que sobrevive son sobre todo avisos en directo, límites de intentos y salidas de compra, que prueban otras clases no lanzadas en ese grupo. Destapó un hueco real: ningún test comprobaba el importe que se pide a la pasarela ni que se ordene la devolución. Lo cubre `GatewayRequestsTests`.
- **k6** (`./run.sh full crowd`, 1.000 compradores, dos copias, tras la quinta pasada): 685 plazas pagadas, 2.987 conflictos resueltos, reserva p95 17 ms, zona general 200 de 200, **ninguna invariante violada** (incluida «una compra por cuenta»), ningún pedido pendiente.
- **Navegador:** los seis recintos, en móvil claro y escritorio oscuro, sin desbordes. En la quinta pasada, además, a 320 px, con dos pestañas, sin red y con teclado.

## Dudas resueltas (28-12-2026)

1. **Comprador que pasa a organizador:** no se puede si tiene entradas, un pago en curso o una compra a medias (409 `ACCOUNT_HAS_PURCHASES`).
2. **Salir del formulario de evento sin guardar:** pregunta antes, también al cerrar la pestaña o la sesión. Cerrar sesión pasa ahora por `/salir`, que solo funciona desde el menú.
3. **Venta cerrada:** se puede pagar solo con la reserva ya hecha. Ya era así.
4. **Correos como `a@localhost`:** se aceptan por ahora.

Al hacerlo apareció otro fallo: el diálogo de rechazar un evento se cancelaba con el botón «Mantener la reserva». Ahora dice «Cancelar».

## Sexta pasada: lista de la v1 (29-12-2026)

Fallos, mejoras, decisiones y casos (104 a 163): [fase-11-lista.md](fase-11-lista.md).

### Qué hay de nuevo por dentro

- **Migraciones:** `V13` (duración, funciones, una compra por evento aunque tenga varias fechas) y `V14` (cancelado, portada, petición de cambios, historial, nombre visible, último acceso). Solo añaden: los datos que ya tengas siguen.
- **Funciones:** cada fecha es una fila de `event` y `series_id` las une. La restricción de «una venta a la vez» y la de «una compra por evento» van por serie.
- **Cambio de fecha** (`FunctionChange`): aparta las plazas nuevas en Redis, cambia el pedido en PostgreSQL y devuelve las antiguas. Los códigos de las entradas son nuevos.
- **Cancelar** (`EventRefunds`): los pedidos pagados se reembolsan una vez y sus entradas se anulan en la misma transacción. Un cobro que llega tarde también acaba devuelto.
- **Recinto ocupado:** `SaleCalendar.requireVenueFree`, al enviar y al aprobar. Qué se puede hacer en cada recinto, en `VenueRules`.
- **Control del sistema** (`SalesHealth`): las mismas comprobaciones que `check-invariants.sql`, en vivo.

### Tests existentes que han cambiado en la sexta pasada

Cambian porque ha cambiado la regla que comprobaban:

- **Aprobado ya no se edita, y la hora se ocupa al enviar:** `OrganizerEditTests`, `LockedBySalesTests`, `EventCategoryTests`, `ReopenSaleTests`, `AdminReviewTests`, `ConcurrentApprovalTests`. En `ConcurrentSaleChangesTests` se borra `anEditWaitsForThePurchaseInCourseAndThenSeesIt`: esa edición ya no existe.
- **La venta cerrada va al final y desaparece a las 24 horas:** `CatalogApiTests.eventsAreSortedByDateClosestFirst` y `CatalogListTests`.
- **Las fechas de un evento comparten venta:** `DemoDataTests` compara ventas de eventos distintos.
- **Solo la preparación:** `ManagementApiTest` y `TestFixtures`.
- **Cerrar sesión con una petición a medias:** `InternalErrorTests`. Para cerrar las demás sesiones al cambiar la contraseña, Redis las guarda ahora por cuenta, y con ese modo la petición que ya estaba en curso se responde en vez de dar 401. El test comprueba lo importante: la sesión cerrada no revive.
- **El catálogo está en `/eventos`:** `CatalogPage`, `CatalogFilters` (abre antes el panel), `FilterIsHelp`, `BreakingApp`, `LanguageAndTheme`, `SaleWindows`, `BackAndTimer`, `TicketsPages`. En `RoleHomes`, el comprador empieza en el inicio.
- **Pantallas nuevas de gestión:** `Organizer` (el formulario envía además duración, fechas y portada), `SaleWindows`, `BreakingManage`, `Admin`.
- **Un concierto en el estadio dibuja escenario:** `VenueShapes` usa ahora un partido.

### Límites conocidos

- Si el backend se cae justo entre cambiar la fecha en PostgreSQL y devolver las plazas en Redis, esas plazas antiguas salen como vendidas hasta que se reconstruya Redis. Nunca se vende de más.
- Cambiar de fecha no permite cambiar de zona ni de cantidad.
- En móvil, una sección en diagonal no cabe entera: hay que desplazar el mapa, que empieza centrado.
- La devolución es simulada, como el pago.

### Verificación (29-12-2026)

- **Tests:** backend 1.320 (la batería completa y, repetidas después, las clases tocadas), web 308, en verde; tipos, lint y build limpios. En la batería completa se agotó la espera de Redis en dos tests (`SaleCloseTests` y `TwoCopiesTests`) por saturación de la máquina; repetidos solos, pasan.
- **Cancelación:** sin el código que devuelve el dinero fallan 22 de sus 53 tests.
- **k6** (`./run.sh full crowd`, 1.000 compradores, dos copias): 688 plazas pagadas, 2.876 conflictos resueltos, reserva p95 50 ms, zona general 200 de 200, **ninguna invariante violada**, ningún pedido pendiente. El p95 sube respecto a la pasada anterior (17 ms) con otros procesos en marcha en la máquina; el objetivo es 500.
- **PIT:** cambio de fecha 45 de 52 (87 %) y devoluciones 5 de 7. Lo que sobrevive en las devoluciones es el aviso en directo al comprador. En el cambio de fecha destapó dos casos sin test, el aforo cuando Redis ha perdido los datos y el cambio a la vez que la cancelación: son los casos 162 y 163, que ya fallan si se quita cualquiera de las dos protecciones. De paso, el aforo lleno respondía con el código equivocado: ahora es `ZONE_FULL`. `OrderService` y `ReservationService` 105 de 134 (78 %; 87 % de lo que ejecuta el grupo de tests lanzado): casi todo lo que sobrevive son avisos en directo, límites de intentos, salidas de compra y pagos sin respuesta, que prueban clases no incluidas en ese grupo. Destapó un tercer caso sin test, la misma tarjeta pagando a la vez en dos fechas: caso 161 (con el candado roto a propósito lo detecta 2 de cada 40 veces, porque depende de que las peticiones coincidan; con el código real, 0 fallos en 90).
- **Navegador** (320, 390 y 1.280 px, sin desbordes): compra, cambio de fecha, impresión, plano sin abrir, petición de cambios y su aceptación, cancelación con devolución y panel de control.

## Séptima pasada: lo siguiente a hacer

Pedido por el usuario el 29-12-2026, en este orden.

### 1. Correcciones

- [ ] **Orientación de las butacas.** En «Mis entradas», al ver dónde te sientas, las butacas no están orientadas hacia el escenario como en el recinto real. Arreglarlo y revisar si se repite en las demás pantallas con asientos. *Empezado:* cambiados el dibujo de la butaca, el giro de las filas, el lado del escenario y el estadio tumbado; falta comprobarlo en el navegador.
- [ ] **Formulario de crear evento.** Poner el mapa a la derecha para no tener que bajar tanto. En general, aprovechar mejor el espacio: ninguna página con columnas vacías.
- [ ] **Calendario propio de los eventos.** Falta en el formulario de reapertura de venta. *Empezado:* solo los tests.
- [ ] **Ingresos.** Texto del usuario: «Como organizador que me importa ver los ingresos? solo quiero ver como funciona todo». *Por aclarar:* el test ya escrito los quita del panel del administrador y los mantiene en el del organizador. Hay que confirmar a quién se le quitan antes de programarlo; si es al organizador, afecta a los casos 48 y 159.

### 2. Repaso de diseño

Después de las correcciones, con las skills `impeccable` y `unslop-ui`, respetando `DESIGN.md`, y en **todas** las pantallas, componentes y elementos, sin excepciones:

- [ ] Critique, elemento por elemento.
- [ ] Lista de lo que cambiaría `unslop-ui`: textos, iconos, tokens y jerarquía.
- [ ] Adapt, sobre todo sin cortes en móvil.
- [ ] Harden: errores, datos inválidos, vacíos y concurrencia.
- [ ] Audit y polish, para cerrar la fase.

### Tests en rojo (29-12-2026)

Web: 313 en verde y 4 en rojo.

- `SeatsAndSales.test.tsx` (casos 164 a 170): fallan los tres del calendario (167 y 168) y del panel del administrador (169 y 170), que aún no tienen código.
- `BuyerPages.test.tsx`, caso 156: exige que una sección lateral gire como mucho 90°, y con la nueva orientación la 101 de la arena gira 105°. Decidir si se corrige el giro o si ha cambiado la regla; no se toca el test sin avisar al usuario.

## Para retomar

1. **Node 22.22 o superior** (Vitest no arranca con Node 20).
2. `docker compose up -d`. Una base anterior a la cuarta pasada hay que recrearla con `docker compose down -v` (borra los datos locales); la de este equipo ya se recreó el 28-12-2026. Para ver el evento con varias fechas hace falta una base nueva: los datos de demo solo se crean en una vacía.
3. `cd backend && ./mvnw spring-boot:run -Dspring-boot.run.profiles=demo` y `cd frontend && npm install && npm run dev`.
4. Revisar con las tres cuentas (`buyer@`, `organizer@`, `admin@tikka.test`, contraseña `demo-password`).

Queda por hacer antes de cerrar:

- [ ] La [séptima pasada](#séptima-pasada-lo-siguiente-a-hacer).
- [ ] Revisión visual del usuario.

## Git recomendado

La sexta pasada ya tiene sus commits. Lo pendiente de la séptima (el segundo commit deja 4 tests en rojo, ver arriba):

```bash
git add docs/fases/fase-11.md docs/fases/README.md
git commit -m "docs(phase-11): record the seventh pass as the next steps"

git add frontend/src/features/seats frontend/src/lib/venuePlans.ts frontend/src/styles/pages.css frontend/src/pages/phase11/SeatsAndSales.test.tsx
git commit -m "feat(frontend): turn the seats to face the stage as in the venue"
```
