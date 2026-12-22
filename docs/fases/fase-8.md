# Fase 8 · Organizador y administrador

**Estado:** terminada el 22 de diciembre de 2026. Casos aprobados por el usuario por adelantado. 77 tests de la fase; `./mvnw verify` completo (fases 1 a 8): 704, todos en verde.

## Qué entra y qué no

**Entra:** el organizador crea, edita y envía a revisión sus eventos sobre recintos predefinidos; el administrador aprueba o rechaza y concede el rol de organizador; reglas de apertura de venta y de edición.

**No entra:** editor de recintos, cancelar eventos, quitar el rol de organizador, pantallas (fase 10).

## Contrato

Errores como `ProblemDetail` con `code` (ver [fase 4](fase-4.md)). Todo pide sesión y token CSRF en los `POST`/`PUT`. Sin sesión: 401. Con otro rol: 403 `ACCESS_DENIED`. Los roles salen de la sesión: quien recibe el rol de organizador debe volver a iniciar sesión para usarlo.

| Endpoint | Rol | Qué hace |
|---|---|---|
| `GET /api/organizer/venues` | organizador | Recintos y sus zonas |
| `POST /api/organizer/events` | organizador | Crea un borrador (201) |
| `GET /api/organizer/events` | organizador | Mis eventos, de cualquier estado |
| `GET /api/organizer/events/{id}` | organizador | Uno mío |
| `PUT /api/organizer/events/{id}` | organizador | Lo edita |
| `POST /api/organizer/events/{id}/submit` | organizador | Lo envía a revisión |
| `GET /api/admin/events?status=` | administrador | Eventos por estado (`IN_REVIEW` por defecto) |
| `GET /api/admin/events/{id}` | administrador | Detalle de cualquiera |
| `POST /api/admin/events/{id}/approve` | administrador | Aprueba |
| `POST /api/admin/events/{id}/reject` | administrador | Rechaza, con motivo |
| `POST /api/admin/organizers` | administrador | Concede el rol de organizador |

El administrador no gestiona eventos como organizador (403) ni el organizador revisa (403).

**Recinto:** `{"id": 1, "name": "Teatro Aurora", "zones": [{"id": 3, "name": "Platea", "type": "SEATED"}]}`.

**Cuerpo de crear y editar:**

```json
{"venueId": 1, "name": "Noche de jazz", "startsAt": "2027-03-10T20:00:00Z",
 "saleOpensAt": "2027-02-01T10:00:00Z", "purchaseLimit": 4,
 "zones": [{"zoneId": 3, "price": "35.00"}, {"zoneId": 4, "price": "20.00", "capacity": 300}]}
```

**Evento (organizador):**

```json
{"id": 9, "name": "Noche de jazz", "venueId": 1, "venueName": "Teatro Aurora", "status": "DRAFT",
 "startsAt": "…", "saleOpensAt": "…", "purchaseLimit": 4, "rejectionReason": null,
 "zones": [{"zoneId": 3, "zoneName": "Platea", "type": "SEATED", "price": "35.00", "capacity": null}]}
```

`status`: `DRAFT`, `IN_REVIEW`, `REJECTED` o `APPROVED`. La vista del administrador añade `organizerEmail`; su lista trae `id`, `name`, `organizerEmail`, `venueName`, `startsAt`, `saleOpensAt` y `status`, ordenada por apertura de venta y `id`.

**Conceder rol:** `{"email": "ana@mail.com"}`. Devuelve 200 con `{"id", "email", "role"}`.

## Reglas

**Crear y editar (validación, 400):**

- `VALIDATION_ERROR`: nombre vacío o de más de 150 caracteres, fechas ausentes, `purchaseLimit` fuera de 1 a 10, precio ausente o negativo, `zones` vacío.
- `INVALID_VENUE`: el recinto no existe.
- `INVALID_ZONES`: una zona no es de ese recinto, está repetida, una numerada trae `capacity`, o una general no la trae o no es mayor que 0.
- `INVALID_DATES`: la apertura de venta no es anterior al inicio del evento.

Un organizador solo ve y toca sus eventos: el de otro da 404 `EVENT_NOT_FOUND`, igual que uno inexistente (en `GET`, `PUT` y `submit`). Un evento nuevo queda en `DRAFT` y es del organizador que lo crea.

**Qué se puede editar según el estado:**

| Estado | Edición |
|---|---|
| `DRAFT`, `REJECTED` | Todo |
| `IN_REVIEW` | Nada: 409 `EVENT_NOT_EDITABLE` |
| `APPROVED`, venta sin abrir | Nombre, inicio, límite, precios y aforos. No la apertura de venta, el recinto ni el conjunto de zonas: 409 `EVENT_NOT_EDITABLE` |
| `APPROVED`, venta abierta | Solo nombre e inicio. Cambiar precios, aforos o límite: 409 `SALE_OPEN_LOCKED`. Lo demás: 409 `EVENT_NOT_EDITABLE` |

Editar no cambia el estado. En `PUT`, mandar el mismo valor que ya tiene no cuenta como cambiarlo. Los eventos aprobados siguen saliendo en el catálogo público con los datos editados.

**Enviar a revisión:** solo desde `DRAFT` o `REJECTED` (si no, 409 `INVALID_STATE`) y con la apertura de venta en el futuro (si no, 409 `SALE_DATE_IN_PAST`). Pasa a `IN_REVIEW`.

**Aprobar:** solo desde `IN_REVIEW` (si no, 409 `INVALID_STATE`). Si otro evento **aprobado** (de cualquier recinto) tiene su apertura de venta a menos de 1 hora de la de este, 409 `SALE_OPENING_TOO_CLOSE` con la propiedad `conflictingEventId`; con exactamente 1 hora, se aprueba. La comprobación y el cambio de estado son atómicos: dos aprobaciones simultáneas de eventos con aperturas demasiado cercanas no pueden aprobar las dos. Un evento aprobado aparece en el catálogo público.

**Rechazar:** solo desde `IN_REVIEW` (si no, 409 `INVALID_STATE`). Cuerpo `{"reason": "…"}`, obligatorio y de hasta 500 caracteres (si no, 400 `VALIDATION_ERROR`). Pasa a `REJECTED` y el organizador ve el motivo en `rejectionReason`. Al corregirlo y reenviarlo, el motivo se borra.

**Conceder rol:** `BUYER` pasa a `ORGANIZER`; si ya lo es, 200 sin cambios. Si el destinatario es administrador: 409 `CANNOT_CHANGE_ADMIN`. Email inexistente: 404 `ACCOUNT_NOT_FOUND`. El email se compara sin distinguir mayúsculas. Email ausente o con formato inválido: 400 `VALIDATION_ERROR`.

## Casos a probar

Todos por la API HTTP, con PostgreSQL y Redis reales y sin mocks. Las cuentas y recintos de cada test los prepara el test.

### Acceso por rol

1. Sin sesión, todos los endpoints de organizador y administrador dan 401.
2. Un comprador recibe 403 en todos ellos.
3. Un administrador recibe 403 en los de organizador.
4. Un organizador recibe 403 en los de administrador.
5. Un `POST`/`PUT` sin token CSRF da 403.
6. Quien recibe el rol de organizador puede usarlo tras volver a iniciar sesión.

### Organizador: crear y ver

7. Lista de recintos con sus zonas y tipos.
8. Crear un evento válido da 201, queda en `DRAFT`, con sus zonas, precios y aforos, y es mío.
9. Validación: cada caso de `VALIDATION_ERROR`, `INVALID_VENUE`, `INVALID_ZONES` e `INVALID_DATES` da su 400.
10. Un borrador no sale en el catálogo público ni en su detalle.
11. Mi lista trae mis eventos de todos los estados y ninguno de otro organizador.
12. El detalle de uno mío funciona.

### Organizador: propiedad (IDOR)

13. Ver el evento de otro organizador: 404 `EVENT_NOT_FOUND`, igual que uno inexistente.
14. Editar el de otro: 404, y el evento no cambia.
15. Enviar a revisión el de otro: 404, y sigue en `DRAFT`.
16. Un administrador no puede editar ni enviar eventos de nadie (403).

### Organizador: editar

17. En `DRAFT` se edita todo, incluido el recinto y las zonas, con las mismas validaciones.
18. En `REJECTED` se edita todo.
19. En `IN_REVIEW`: 409 `EVENT_NOT_EDITABLE`.
20. `APPROVED` con venta sin abrir: se cambian nombre, inicio, límite, precios y aforos; cambiar la apertura, el recinto o las zonas da 409 `EVENT_NOT_EDITABLE`.
21. `APPROVED` con venta abierta: se cambian nombre e inicio; cambiar precio, aforo o límite da 409 `SALE_OPEN_LOCKED`, y el evento no cambia.
22. En `APPROVED`, mandar los mismos precios y apertura no da error.
23. Tras editar un aprobado, el catálogo público muestra los nuevos datos.

### Enviar a revisión

24. Desde `DRAFT` pasa a `IN_REVIEW`.
25. Desde `REJECTED` pasa a `IN_REVIEW` y se borra el motivo de rechazo.
26. Desde `IN_REVIEW` o `APPROVED`: 409 `INVALID_STATE`.
27. Con la apertura de venta en el pasado: 409 `SALE_DATE_IN_PAST`.

### Administrador: revisar

28. La lista trae por defecto solo `IN_REVIEW`, con el email del organizador, y se puede filtrar por otro estado; un estado inválido da 400 `VALIDATION_ERROR`.
29. El detalle de un evento de cualquier estado funciona; uno inexistente da 404.
30. Aprobar desde `IN_REVIEW` lo pasa a `APPROVED` y sale en el catálogo público.
31. Aprobar desde otro estado: 409 `INVALID_STATE`.
32. Aprobar con otro aprobado cuya apertura está a menos de 1 hora (antes o después, de otro recinto): 409 `SALE_OPENING_TOO_CLOSE` con `conflictingEventId`, y sigue `IN_REVIEW`.
33. Con exactamente 1 hora de diferencia, se aprueba.
34. Solo cuentan los aprobados: uno en `IN_REVIEW`, `DRAFT` o `REJECTED` cercano no impide aprobar.
35. Dos aprobaciones simultáneas de eventos con aperturas a menos de 1 hora: exactamente una da 200 y la otra 409.
36. Rechazar con motivo lo pasa a `REJECTED`; el organizador lo ve en `rejectionReason`.
37. Rechazar sin motivo o con más de 500 caracteres: 400 `VALIDATION_ERROR`. Desde otro estado: 409 `INVALID_STATE`.
38. Aprobar o rechazar un evento inexistente: 404 `EVENT_NOT_FOUND`.
39. Ciclo completo: crear, enviar, rechazar, corregir, reenviar, aprobar, con la venta posterior funcionando (se puede reservar en el evento aprobado).

### Conceder rol

40. Un comprador pasa a organizador; tras volver a entrar, usa los endpoints de organizador.
41. Si ya es organizador: 200 sin cambios.
42. A un administrador: 409 `CANNOT_CHANGE_ADMIN`.
43. Email inexistente: 404 `ACCOUNT_NOT_FOUND`; ausente o inválido: 400.
44. El email se compara sin distinguir mayúsculas.

## Cambios en el código

- Migración `V6`: columna `event.rejection_reason`.
- Módulo `organizer`: recintos, crear, editar y enviar. Módulo `admin`: revisar, aprobar, rechazar y conceder roles (la concesión pasa por una fachada pública de `account`).
- `SecurityConfig`: `/api/organizer/**` solo `ORGANIZER`, `/api/admin/**` solo `ADMIN`.

## Resultados

- **Rojo antes del código:** 77 tests, 74 en rojo y 3 en verde de forma legítima (el 404 de un id inexistente y el 401 sin sesión ya los daba Spring).
- **Con el código:** un solo error, de un test (leía una lista donde había un texto).
- **Mutaciones a mano, todas muertas:** sin candado de aprobación (el test de concurrencia lo detecta), sin filtro de propietario, límite de 1 hora inclusivo, venta abierta sin bloqueo, `/api/admin/**` sin rol, no borrar el motivo, permitir apertura pasada, degradar a un administrador, cambiar zonas de un aprobado, editar en revisión y contar eventos no aprobados.
- **Decisiones:** al editar un evento aprobado, mandar el mismo valor no cuenta como cambiarlo; el candado de aprobación es global (`pg_advisory_xact_lock`) porque cada aprobación se compara con todas las demás; quien recibe el rol de organizador necesita volver a iniciar sesión.
- **Pendiente para después:** quitar el rol de organizador (fuera de alcance).

## Git recomendado (fases 7 y 8 juntas)

Antes: `git status` y comprueba que todo está cubierto.

```bash
git add backend/src/main/resources/redis backend/src/main/java/com/tikka/booking backend/src/main/java/com/tikka/realtime backend/src/main/java/com/tikka/order/OrderService.java backend/src/test/java/com/tikka/PaymentApiTest.java backend/src/test/java/com/tikka/realtime backend/src/main/resources/application.properties
git commit -m "feat(realtime): stream seat availability and personal notices over SSE"

git add backend/src/main/java/com/tikka/recommendation backend/src/test/java/com/tikka/recommendation backend/src/main/java/com/tikka/catalog/CatalogLookup.java
git commit -m "feat(recommendation): recommend seats and places from the buyer preferences"

git add backend/src/main/resources/db/migration/V6__event_review.sql backend/src/main/java/com/tikka/account backend/src/main/java/com/tikka/organizer backend/src/main/java/com/tikka/admin backend/src/main/java/com/tikka/SecurityConfig.java backend/src/test/java/com/tikka/ManagementApiTest.java backend/src/test/java/com/tikka/organizer backend/src/test/java/com/tikka/admin
git commit -m "feat(organizer): let organizers author events and administrators review them"

git add backend/src/test/java/com/tikka/ModularityTests.java docs/fases
git commit -m "docs: add phase 7 and 8 summaries"
```

Nota: `CatalogLookup.java` lo tocan las dos fases (zonas de un evento y recintos/eventos de cualquier estado); si prefieres commits estrictos, añádelo al commit de organizador. `backend/src/main/java/com/tikka/booking` incluye `RedisOutageFilter.java` y `ZoneOccupancy.java`.
