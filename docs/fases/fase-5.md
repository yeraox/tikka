# Fase 5 · Reservas

**Estado:** contrato y casos pendientes de aprobar. Todavía no hay código.

## Qué entra y qué no

**Entra:** reservar, consultar, ampliar y soltar; caducidad; disponibilidad por zona; asientos accesibles con acompañante; límites; tope de peticiones; comportamiento si Redis no responde.

**No entra** (fase 6): cobrar, pedidos, plazas vendidas o pendientes, el límite que cuenta lo ya comprado, y reconstruir Redis desde PostgreSQL (hoy no hay nada vendido que reconstruir). Tampoco el tiempo real por SSE (fase 7).

## Contrato de la API

Todos los errores son `ProblemDetail` con `code` (ver [fase 4](fase-4.md)). Los endpoints de reservas piden sesión y token CSRF; la disponibilidad es pública.

| Endpoint | Qué hace |
|---|---|
| `POST /api/events/{eventId}/reservations` | Crea una reserva (201) |
| `GET /api/reservations` | Mis reservas activas |
| `GET /api/reservations/{id}` | Una reserva mía |
| `POST /api/reservations/{id}/extend` | Amplía el tiempo, una sola vez |
| `DELETE /api/reservations/{id}` | La suelta (204) |
| `GET /api/events/{eventId}/zones/{zoneId}/seats` | Asientos de una zona numerada, con su estado |
| `GET /api/events/{eventId}/zones/{zoneId}/availability` | Aforo y plazas libres de cualquier zona |

**Crear.** Zona numerada: `seatIds` obligatorio y sin `quantity`. Zona general: `quantity` (≥ 1) obligatorio y sin `seatIds`.

```json
{"zoneId": 12, "seatIds": [101, 102], "accessibilityDeclared": false}
{"zoneId": 13, "quantity": 2}
```

**Reserva** (respuesta de crear, consultar y ampliar):

```json
{"id": "7d1c…", "eventId": 5, "zoneId": 12, "seatIds": [101, 102], "quantity": 2,
 "expiresAt": "2026-12-22T12:10:00Z", "extended": false}
```

En zona general `seatIds` es `[]`. `quantity` es siempre el número de plazas.

**Asientos:** `[{"id": 101, "row": "A", "number": 1, "x": 10.0, "y": 5.0, "accessible": true, "companionSeatId": 102, "status": "FREE"}]`. `status` es `FREE` o `HELD` (`SOLD` llega en la fase 6). `companionSeatId` es `null` si no es accesible.

**Disponibilidad:** `{"capacity": 120, "available": 117}`.

## Reglas

**Orden de comprobación** (para que cada error sea predecible):

1. Sin sesión: 401.
2. Tope de peticiones: 429 `RATE_LIMITED`, con cabecera `Retry-After`.
3. Evento inexistente o no aprobado: 404 `EVENT_NOT_FOUND`.
4. Venta sin abrir: 409 `SALE_NOT_OPEN`.
5. Selección inválida: 400 (`INVALID_SELECTION`, `ACCESSIBILITY_DECLARATION_REQUIRED` o `COMPANION_REQUIRES_ACCESSIBLE_SEAT`).
6. Ya hay una reserva activa mía en este evento: 409 `ALREADY_RESERVED_IN_EVENT`.
7. Ya tengo 2 reservas activas: 409 `TOO_MANY_ACTIVE_RESERVATIONS`.
8. Más plazas que el límite del evento: 409 `PURCHASE_LIMIT_EXCEEDED`.
9. Disponibilidad: 409 `SEATS_UNAVAILABLE` (con `unavailableSeatIds`) o `ZONE_FULL`.

Si Redis no responde en cualquier endpoint de reservas: 503 `RESERVATIONS_UNAVAILABLE`. El catálogo sigue respondiendo.

**Selección inválida:** zona que no es del evento, asientos que no son de la zona, repetidos, lista vacía o `quantity` < 1, o mezclar `seatIds` con `quantity`.

**Accesibles:** un asiento accesible exige `accessibilityDeclared: true`. Un asiento de acompañante solo se reserva junto con su asiento accesible. Ambos cuentan para el límite.

**Tiempos** (configurables, con estos valores por defecto): duración 10 minutos, ampliación 5 minutos, una sola ampliación. Una reserva caducada o soltada deja de existir: consultarla, ampliarla o soltarla da 404 `RESERVATION_NOT_FOUND`, igual que una reserva ajena.

## Cómo se guarda (Redis)

- Un script Lua atómico comprueba y aparta todas las plazas de una vez, o ninguna.
- La caducidad se decide con un instante guardado y el reloj de Redis. Cada operación trata como libre lo que ya caducó, sin depender del barrido.
- Una tarea cada segundo limpia las reservas caducadas (no se usan las notificaciones de caducidad de Redis, que no garantizan entrega).
- Las reservas activas de una cuenta se guardan aparte. Ese límite entre eventos hace que Redis tenga que ser una sola instancia, no un clúster. Es una decisión consciente.

## Datos

Migración nueva: `seat` (zona, fila, número, `x`, `y`, `accessible`, `companion_seat_id`). Un asiento de acompañante es el que otro asiento accesible tiene como acompañante.

Datos de demo: asientos en cada zona numerada, con dos asientos accesibles y sus acompañantes en la primera fila. Pabellón Norte, Gradas: 500 asientos (20 filas × 25), el tamaño de la prueba de carga.

## Dónde se prueba

**La API HTTP, con PostgreSQL y Redis reales.** Detecta: reglas, concurrencia, caducidad, seguridad. No detecta: rendimiento con dos copias del backend (fase 9) ni el navegador.

La caducidad se prueba con tiempos cortos configurados en el test (2 segundos), porque el reloj es el de Redis.

El caso 29 pausa el contenedor de Redis para simular que no responde.

## Casos a aprobar

### Zonas numeradas

1. Reservar asientos libres devuelve la reserva con sus asientos y una caducidad de 10 minutos. Para los demás, esos asientos pasan a `HELD`.
2. Reservar un asiento que otro tiene reservado da 409 `SEATS_UNAVAILABLE` con el asiento en `unavailableSeatIds`, y los otros asientos pedidos **no** quedan reservados.
3. Dos compradores piden `[A, B]` y `[B, C]` a la vez: solo uno consigue su reserva y el otro no se queda con nada.
4. 20 compradores piden el mismo asiento a la vez: exactamente 1 lo consigue.
5. Sin sesión se recibe 401.
6. Selecciones inválidas dan 400 `INVALID_SELECTION`: asientos de otra zona, de otro evento, repetidos, lista vacía, y mezclar `seatIds` con `quantity`.

### Zonas generales

7. Reservar 3 plazas baja las disponibles en 3.
8. Pedir más plazas de las disponibles da 409 `ZONE_FULL` y no reserva ninguna.
9. Con aforo 10 y 50 compradores pidiendo 1 plaza a la vez, exactamente 10 lo consiguen y nunca hay más reservadas que el aforo.

### Reglas de compra

10. Antes de la apertura de venta: 409 `SALE_NOT_OPEN`.
11. Pedir más plazas que el límite del evento (4 por defecto): 409 `PURCHASE_LIMIT_EXCEEDED`.
12. El límite lo marca cada evento: con `purchase_limit = 2`, la tercera plaza se rechaza.
13. Una segunda reserva mía en el mismo evento: 409 `ALREADY_RESERVED_IN_EVENT`.
14. Puedo tener 2 reservas activas en eventos distintos, y la tercera da 409 `TOO_MANY_ACTIVE_RESERVATIONS`.
15. Una reserva caducada o soltada no cuenta para ese máximo.

### Asientos accesibles

16. Reservar un asiento accesible sin declararlo da 400 `ACCESSIBILITY_DECLARATION_REQUIRED`.
17. Con la declaración, se puede reservar el asiento accesible solo o con su acompañante. Con acompañante cuentan 2 para el límite.
18. Reservar un asiento de acompañante sin su asiento accesible da 400 `COMPANION_REQUIRES_ACCESSIBLE_SEAT`.

### Caducidad, ampliación y liberación

19. Pasado el tiempo, la reserva caduca y los asientos vuelven a estar libres (`FREE`).
20. En cuanto caduca, otro comprador puede reservar esos asientos, aunque el barrido de limpieza no haya pasado todavía.
21. Ampliar suma el tiempo de ampliación a la caducidad y marca `extended: true`.
22. Ampliar una segunda vez da 409 `EXTENSION_ALREADY_USED`.
23. Ampliar una reserva ya caducada da 404 `RESERVATION_NOT_FOUND`.
24. Soltar una reserva libera sus asientos al momento: otro comprador puede reservarlos.
25. Ver, ampliar o soltar la reserva de otra persona da 404 `RESERVATION_NOT_FOUND`.
26. `GET /api/reservations` lista mis reservas activas y no las caducadas ni las soltadas.

### Disponibilidad

27. La lista de asientos de una zona muestra cada uno con fila, número, posición, si es accesible, su acompañante y su estado (`FREE` o `HELD`). Es pública.
28. La disponibilidad de una zona general (y de una numerada) da aforo y plazas libres.

### Robustez

29. Si Redis no responde, reservar da 503 `RESERVATIONS_UNAVAILABLE` y el catálogo sigue dando 200.
30. Pasado el tope de peticiones (10 reservas por minuto y cuenta), la siguiente da 429 `RATE_LIMITED` con `Retry-After`.
31. Los datos de demo incluyen asientos en cada zona numerada, con asientos accesibles y su acompañante contiguo.

## Cómo se trabaja (protocolo del `CLAUDE.md`)

1. Apruebas este contrato y los casos.
2. **Un subagente escribe los tests**. Solo ve este documento, el glosario, la infraestructura de tests y los tests existentes. No ve el código de `src/main`.
3. Se ven fallar. El código se escribe para ponerlos en verde, de uno en uno.
4. Ningún test se cambia sin avisarte y explicarte por qué.
5. Antes de cerrar: mutation testing con PIT sobre el módulo `booking`.
