# Fase 6 · Pedidos y pago

**Estado:** terminada el 22 de diciembre de 2026. 214 tests de pedidos y pago; `./mvnw verify` completo (con modularidad): 401, todos en verde.

## Qué entra y qué no

**Entra:** pagar una reserva, pasarela simulada con webhook, temporizador congelado, un reintento, reembolso del cobro tardío, límite por cuenta y por tarjeta (contando lo ya comprado), "Mis entradas", asientos vendidos y reconstrucción de Redis desde PostgreSQL.

**No entra:** dinero real, pasarela externa (v1.x), envío de entradas por email, devoluciones a petición del comprador.

## Contrato de la API

Errores como `ProblemDetail` con `code` (ver [fase 4](fase-4.md)). Todo pide sesión y token CSRF, salvo el webhook, que pide firma.

| Endpoint | Qué hace |
|---|---|
| `POST /api/reservations/{id}/orders` | Paga una reserva mía: crea el pedido (202) |
| `GET /api/orders/{id}` | Un pedido mío |
| `GET /api/tickets` | Mis entradas |
| `POST /api/webhooks/payments` | Respuesta de la pasarela (firmada) |

**Pagar:** `{"cardNumber": "4242424242424242"}`. De 13 a 19 dígitos. Tikka no guarda el número: solo los 4 últimos y una huella para contar entradas por tarjeta. (Con una pasarela real, el número no pasaría nunca por el servidor: lo cambiaría el navegador por un token. Es una simplificación de la simulación.)

**Tarjetas de la pasarela simulada:**

| Número | Respuesta |
|---|---|
| `4000000000000002` | Rechaza |
| `4000000000009999` | No contesta nunca |
| cualquier otro válido (p. ej. `4242424242424242`) | Aprueba |

**Pedido:**

```json
{"id": "5b0c…", "status": "PENDING", "reservationId": "7d1c…", "eventId": 5, "zoneId": 12,
 "quantity": 2, "amount": "70.00", "attempt": 1, "cardLast4": "4242", "tickets": []}
```

`status`: `PENDING`, `PAID`, `FAILED`, `EXPIRED` o `REFUNDED`. `attempt` es el número de cobro de esa cuenta en ese evento. `tickets` solo se rellena en `PAID`.

**Entrada** (`GET /api/tickets`, ordenadas por fecha del evento; no salen las reembolsadas):

```json
{"code": "K7QX-4M2D-9TRB", "orderId": "5b0c…", "eventId": 5, "eventName": "Noches de verano",
 "startsAt": "2027-01-16T20:00:00Z", "zoneName": "Gradas", "row": "A", "number": 1}
```

`row` y `number` son `null` en zona general.

**Reserva** (cambia respecto a la fase 5): añade `status` (`HELD` o `PAYING`). Mientras está `PAYING`, `expiresAt` es `null`.

**Webhook:** cabecera `X-Signature` = HMAC-SHA256 del cuerpo en hexadecimal, con la clave `tikka.payment.webhook-secret`.

```json
{"eventId": "evt_001", "orderId": "5b0c…", "outcome": "APPROVED"}
```

`outcome`: `APPROVED` o `DECLINED`. Responde 200 si lo procesa o si ya lo había procesado.

**Asientos y disponibilidad:** `status` de un asiento puede ser ahora `SOLD`. En zona general, las vendidas dejan de estar disponibles de forma definitiva.

## Reglas

**Orden al pagar:**

1. Sin sesión: 401. Tarjeta con formato inválido: 400 `VALIDATION_ERROR`.
2. Reserva inexistente, caducada o ajena: 404 `RESERVATION_NOT_FOUND`.
3. Reserva ya en pago: 409 `PAYMENT_IN_PROGRESS`.
4. Se congela el temporizador y se apunta el pedido `PENDING` en PostgreSQL **antes** de cobrar. Si algo de lo siguiente falla, el temporizador se descongela, no se crea pedido y la reserva sigue como estaba:
   - Límite por cuenta (cuenta lo ya comprado y lo pendiente): 409 `PURCHASE_LIMIT_EXCEEDED`.
   - Límite por tarjeta en ese evento, de cualquier cuenta: 409 `CARD_LIMIT_EXCEEDED`.
   - PostgreSQL rechaza las plazas porque otra venta las tiene (aunque Redis lo permitiera): 409 `SEATS_UNAVAILABLE`, y la reserva se libera.
5. Se pide el cobro a la pasarela y se responde 202.

Mientras la reserva está en pago, ampliarla o soltarla da 409 `PAYMENT_IN_PROGRESS`. Al reservar, el límite por evento también cuenta las entradas ya compradas y las pendientes.

**Resultado del cobro (por webhook):**

- **Aprobado:** pedido `PAID`, se crean las entradas (una por plaza, código único e imposible de adivinar), las plazas pasan a vendidas y la reserva desaparece.
- **Rechazado, primera vez** para esa cuenta y evento: pedido `FAILED`, la reserva vuelve a `HELD` con las mismas plazas y con el tiempo que le quedaba al pagar, con un mínimo de 2 minutos (`tikka.payment.min-retry-time`). Se puede pagar otra vez, con otra tarjeta (`attempt` 2).
- **Rechazado, segunda vez** (o posteriores) para esa cuenta y evento: pedido `FAILED` y las plazas se liberan. La cuenta puede volver a reservar, pero ya sin reintento: el siguiente rechazo libera de nuevo.
- **Sin respuesta** en `tikka.payment.response-timeout` (2 minutos): pedido `EXPIRED` y plazas liberadas. Un `APPROVED` que llegue después se reembolsa: pedido `REFUNDED` y sin entradas. Un `DECLINED` tardío no cambia nada.
- **Idempotencia:** un mismo `eventId` repetido, o un resultado sobre un pedido que ya está en un estado final, responde 200 sin cambiar nada (un `DECLINED` sobre un pedido `PAID` se ignora).
- Firma ausente o incorrecta: 401 `INVALID_SIGNATURE`. Pedido inexistente: 404 `ORDER_NOT_FOUND`. Cuerpo inválido: 400 `VALIDATION_ERROR`.

**La pasarela simulada** contesta por el mismo webhook tras `tikka.payment.gateway-delay`. Las plazas de reservas en pago no caducan por su temporizador: solo por el tiempo máximo de respuesta.

## Aclaraciones (de la revisión de los tests)

- El límite por cuenta y el límite por tarjeta son el `purchase_limit` del evento. Los pedidos `PENDING` cuentan para los dos, igual que los `PAID`. Los `FAILED`, `EXPIRED` y `REFUNDED`, no.
- Un `orderId` que no es un UUID en el webhook, o un cuerpo que no es JSON: 400 `VALIDATION_ERROR`.
- La firma se comprueba antes que nada: un `eventId` enviado con firma o cuerpo inválidos no queda gastado.
- Si Redis se vació y la reserva en pago se perdió, un `APPROVED` sigue vendiendo las plazas (la verdad está en PostgreSQL), y el primer `DECLINED` libera las plazas en vez de devolverlas a la reserva.
- Las plazas de un pedido pendiente aparecen como `HELD` en la lista de asientos.

## Cómo se guarda

- Migración `V5__orders.sql`: `orders` (pedido), `order_seat` (una fila por asiento de un pedido; `active` mientras el pedido está `PENDING` o `PAID`), `ticket` (una por plaza pagada, con código único) y `webhook_event` (identificadores ya procesados).
- Restricciones de PostgreSQL, que tienen la última palabra: un asiento solo puede estar en un pedido activo (`PENDING` o `PAID`) por evento, mediante un índice único parcial.
- Las zonas generales comprueban el aforo contra PostgreSQL bloqueando la fila de `event_zone` al crear el pedido.
- Los límites se comprueban bajo candados consultivos (`pg_advisory_xact_lock`) por cuenta y evento, y por tarjeta y evento, para que dos pagos a la vez no se salten el límite.
- Una reserva en pago sigue en Redis con estado `PAYING`: sus plazas siguen apartadas y su temporizador no corre.
- Redis guarda las plazas vendidas y en pago. Si arranca vacío o se vacía, la comprobación de cada reserva detecta que falta su marca de carga y reconstruye desde PostgreSQL (vendidas y pendientes) antes de aceptar la reserva. Además, una tarea periódica compara y corrige.

## Configuración

| Propiedad | Por defecto | Qué |
|---|---|---|
| `tikka.payment.webhook-secret` | `dev-webhook-secret` | Clave de la firma |
| `tikka.payment.gateway-delay` | `PT2S` | Cuánto tarda la pasarela simulada en responder |
| `tikka.payment.response-timeout` | `PT2M` | Máximo sin respuesta |
| `tikka.payment.min-retry-time` | `PT2M` | Tiempo mínimo de la reserva tras el primer rechazo |
| `tikka.payment.sweep-interval` | `PT1S` | Cada cuánto se revisan los pedidos sin respuesta |
| `tikka.reconciliation.interval` | `PT30S` | Cada cuánto se compara Redis con PostgreSQL |

## Dónde se prueba

**La API HTTP, con PostgreSQL y Redis reales**, como en la fase 5. El webhook se prueba enviándolo firmado. Excepciones deliberadas:

- Para vaciar Redis (casos 29 y 30) se usa su cliente directamente: es la forma de simular el fallo, no de verificar el resultado, que se mira por la API.
- El caso 27 prueba la restricción de PostgreSQL directamente con SQL: es la garantía de última palabra, y por la API nunca se llega a ella porque Redis la evita antes.

## Casos (aprobados)

### Pago correcto

1. Pagar una reserva devuelve 202 con el pedido `PENDING` y el importe correcto, y la reserva pasa a `PAYING` con `expiresAt` nulo.
2. Con una tarjeta que aprueba, el pedido acaba `PAID`, con una entrada por plaza y códigos únicos, y los asientos aparecen como `SOLD` en la lista pública.
3. "Mis entradas" muestra mis entradas con evento, zona, fila y número, y no las de otras personas. Sin sesión: 401.
4. En una zona general se crean tantas entradas como plazas, con `row` y `number` nulos, y la disponibilidad baja de forma definitiva.
5. Tras el pago, consultar la reserva da 404.
6. El pedido nunca expone el número de la tarjeta, solo `cardLast4`.

### Reglas al pagar

7. Pagar la reserva de otra persona da 404. Sin sesión, 401.
8. Pagar dos veces seguidas la misma reserva (doble clic) da 409 `PAYMENT_IN_PROGRESS` y solo hay un pedido.
9. Ampliar o soltar una reserva en pago da 409 `PAYMENT_IN_PROGRESS`.
10. Una tarjeta con formato inválido da 400 `VALIDATION_ERROR` y la reserva sigue `HELD`.
11. El límite por cuenta cuenta lo ya comprado: con límite 4, tras comprar 3, reservar 2 da 409 `PURCHASE_LIMIT_EXCEEDED`.
12. El límite por tarjeta se aplica entre cuentas: con límite 2, una cuenta compra 2 con una tarjeta y otra cuenta que intenta pagar 1 con la misma tarjeta recibe 409 `CARD_LIMIT_EXCEEDED`, sin pedido, y su reserva sigue `HELD` con el temporizador en marcha.

### Rechazo

13. Primer rechazo: pedido `FAILED`, la reserva vuelve a `HELD` con los mismos asientos y con al menos el tiempo mínimo.
14. Tras el primer rechazo se puede pagar con otra tarjeta: el pedido tiene `attempt` 2 y se completa.
15. Segundo rechazo: pedido `FAILED`, la reserva desaparece y los asientos quedan `FREE`.
16. Tras un doble rechazo, la cuenta puede reservar otra vez, y con un solo rechazo más ya se liberan las plazas.

### Sin respuesta

17. Mientras la pasarela no contesta, la reserva sigue `PAYING` aunque haya pasado su duración.
18. Pasado el máximo sin respuesta, el pedido es `EXPIRED`, la reserva desaparece y otra persona puede reservar esos asientos.
19. Un `APPROVED` que llega después para un pedido `EXPIRED` da 200, el pedido pasa a `REFUNDED` y no hay entradas.
20. Un `DECLINED` tardío para un pedido `EXPIRED` da 200 y no cambia nada.

### Webhook

21. Firma ausente o incorrecta: 401 `INVALID_SIGNATURE`, y nada cambia.
22. El mismo webhook repetido no duplica entradas: 200 las dos veces y las entradas son las justas.
23. Un `DECLINED` sobre un pedido `PAID` se ignora: sigue `PAID` con sus entradas.
24. Webhook de un pedido inexistente: 404 `ORDER_NOT_FOUND`. Cuerpo inválido: 400.

### Concurrencia y última palabra

25. 30 compradores pagan a la vez por 10 plazas de una zona general: se emiten exactamente 10 entradas y la disponibilidad queda en 0.
26. 20 compradores pagan a la vez por el mismo asiento (cada uno con su intento de reserva): exactamente 1 entrada, y el asiento figura `SOLD`.
27. La restricción de PostgreSQL impide dos filas activas de `order_seat` con el mismo asiento y evento (prueba directa con SQL, sobre `V5__orders.sql`). Que un asiento de un pedido rechazado o caducado se pueda volver a vender ya lo prueban, por la API, los casos 15 y 18.

### Redis vacío o caído

28. Con Redis vacío tras una venta, las plazas vendidas siguen siendo `SOLD` y nadie puede reservarlas.
29. Con Redis vacío mientras hay un pedido pendiente, esas plazas siguen sin poder reservarse.
30. La tarea periódica repone en Redis lo que falte (con Redis vaciado y sin que nadie reserve, al cabo de su intervalo las plazas vendidas figuran `SOLD`).
31. Si Redis no responde al pagar: 503 `RESERVATIONS_UNAVAILABLE`, sin pedido.

## Resultado

- Los 199 tests iniciales (214 con los de huecos) los escribió un subagente que no vio `src/main`. Los vi fallar antes de implementar: 181 fallos y 5 errores, y 13 pasaban ya por razones listadas en su informe (9 son SQL puro sobre V5, 2 son el 401 por defecto, 1 el 503 por la sesión y uno vacuo que se corrigió).
- **PIT** sobre `order`, `payment` y `ReservationHolds`: 138 mutantes, 118 muertos (86 %). Los supervivientes y qué se hizo:
  - Reconciliación periódica no idempotente, reconstrucción tras un fallo de Redis en pleno webhook y limpieza de reservas congeladas sin pedido pendiente: hueco real. Se cerró con 15 tests nuevos (`RedisBlipPaymentTests`, `LostReservationPendingOrderTests` y más casos en `RedisReconciliationTests`).
  - Cerradura por cuenta en PostgreSQL: **redundante**. Una cuenta solo tiene una reserva por evento y su pago está serializado por Redis (`PAYING`). Se quitó. La cerradura por tarjeta sí hace falta: sus tests matan al mutante.
  - Sin efecto observable por la API: el reembolso de la pasarela simulada (solo escribe en el log), el importe que se le pasa a la pasarela, la carrera entre el webhook y la caducidad, y los valores por defecto de la configuración (el contexto de Spring ya está inicializado).
  - No se ha vuelto a pasar PIT entero tras los tests nuevos. Se comprobó que los dos mutantes del script que sobrevivían ahora mueren.
- **Roturas a propósito del Lua nuevo** (6): sin tiempo mínimo tras el rechazo, doble clic permitido, temporizador que no se congela, pendientes que no se restauran, ventas sin marcar el asiento y vender dos veces. Cinco murieron a la primera; la sexta (vender dos veces) sobrevivió, se escribió el test que faltaba y ahora muere. También se rompió el registro de pagos en curso: muere.

## Hallazgos

- Redis puede perder una venta si se cae justo cuando llega el webhook: PostgreSQL ya tiene el pedido pagado, pero Redis no. La reconciliación periódica lo repone, y las reservas congeladas sin pedido pendiente se liberan a los 10 segundos.
- Para repetir una venta con seguridad, Redis guarda los pedidos ya vendidos (`soldorders`): el contador de plazas de una zona general no es idempotente por sí solo.
- Las dependencias entre módulos van en un solo sentido (`payment` → `order` → `booking` → `catalog`/`account`). Para romper el ciclo `booking` ↔ `order`, `booking` define los puertos `BoughtTickets` y `StateRecovery` y `order` los implementa.
- El número de tarjeta pasa por el servidor en esta simulación. Con una pasarela real (v1.x) lo sustituiría un token del navegador.
- Los scripts de Redis asumen una sola instancia (decisión consciente ya anotada en la fase 5).

## Para la prueba de carga (fase 9)

`load-test/check-invariants.sql` tiene las comprobaciones que debe ejecutar k6 al terminar: asiento vendido dos veces, zona por encima del aforo, entradas que no cuadran, límites. Todas deben devolver 0 filas. Todavía no se ha ejecutado contra una base con datos de una prueba.

## Git recomendado (fases 5 y 6 juntas)

Desde `~/tikka`. Las fases tocan los mismos archivos, así que van agrupados por módulo:

```bash
git add backend/src/main/resources/db/migration/V4__seat.sql backend/src/main/java/com/tikka/catalog/CatalogLookup.java backend/src/main/java/com/tikka/DemoData.java backend/src/test/java/com/tikka/DemoDataTests.java
git commit -m "feat(catalog): add seats, seat lookups and demo seats"

git add backend/src/main/java/com/tikka/account
git commit -m "feat(account): carry the account id in the session principal"

git add backend/src/main/java/com/tikka/ApiException.java backend/src/main/java/com/tikka/ProblemJson.java backend/src/main/java/com/tikka/SecurityConfig.java backend/src/main/resources/application.properties
git commit -m "feat: allow error headers, share the problem writer and exempt the payment webhook from csrf"

git add backend/src/main/java/com/tikka/booking backend/src/main/resources/redis backend/src/test/java/com/tikka/IntegrationTest.java backend/src/test/java/com/tikka/TestFixtures.java backend/src/test/java/com/tikka/booking
git commit -m "feat(booking): reserve seats and places atomically in Redis"

git add backend/src/main/resources/db/migration/V5__orders.sql backend/src/main/java/com/tikka/order backend/src/main/java/com/tikka/payment backend/src/test/java/com/tikka/order
git commit -m "feat(order): pay reservations with a simulated gateway and issue tickets"

git add backend/pom.xml load-test
git commit -m "build: add pit mutation testing and the sale invariants check"

git add docs/fases
git commit -m "docs: add phase 5 and 6 summaries"

git push
```
