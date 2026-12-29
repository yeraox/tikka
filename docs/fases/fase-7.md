# Fase 7 · Tiempo real y recomendaciones

**Estado:** terminada el 22 de diciembre de 2026. Casos aprobados por el usuario por adelantado. 226 tests de la fase; `./mvnw verify` completo (fases 1 a 8): 704, todos en verde.

## Qué entra y qué no

**Entra:** mapa en tiempo real por SSE (también con dos copias del backend, con pub/sub de Redis), avisos personales (reserva caducada, estado del pedido) y recomendación de plazas por preferencias.

**No entra:** dibujar el mapa y consumir SSE desde React (fase 10), cola (v1.1).

## Contrato

Errores como `ProblemDetail` con `code` (ver [fase 4](fase-4.md)). Las conexiones SSE son `text/event-stream`.

| Endpoint | Acceso | Qué hace |
|---|---|---|
| `GET /api/events/{eventId}/stream` | público | Cambios de disponibilidad de un evento |
| `GET /api/me/stream` | sesión | Avisos de mi cuenta |
| `GET /api/events/{eventId}/recommendations` | público | Plazas recomendadas según preferencias |

### Mapa en tiempo real (`/api/events/{eventId}/stream`)

404 `EVENT_NOT_FOUND` si el evento no existe o no está aprobado. Si el backend ya tiene `tikka.realtime.max-streams` conexiones abiertas (por defecto 2000, cada copia las suyas): 503 `TOO_MANY_STREAMS`. Al cerrarse una conexión se libera su sitio.

Eventos SSE (`event:` + `data:` en JSON):

| Evento | Datos | Cuándo |
|---|---|---|
| `ready` | `{}` | Nada más conectar, ya suscrito. El cliente pide entonces el estado actual (`/seats`, `/availability`) y aplica los cambios que lleguen. También al reconectar |
| `seats` | `{"zoneId": 12, "status": "HELD", "seatIds": [101, 102]}` | Cambia el estado de asientos de una zona numerada. `status`: `HELD`, `FREE` o `SOLD` |
| `places` | `{"zoneId": 13, "held": 3, "sold": 10}` | Cambia una zona general. El cliente calcula `aforo - held - sold` |
| `ping` | `{}` | Cada `tikka.realtime.heartbeat` (por defecto 15 s), para mantener viva la conexión |

**Qué cambio genera qué mensaje:**

| Cambio | Mensaje |
|---|---|
| Reserva creada | `seats HELD` o `places` |
| Reserva soltada, caducada o cancelada (segundo rechazo, pedido sin respuesta) | `seats FREE` o `places` |
| Pago aprobado | `seats SOLD` o `places` (sin un `FREE` intermedio) |
| Ampliar, empezar a pagar, primer rechazo, reserva rechazada por ocupada, errores | Nada |

La caducidad avisa aunque nadie la haya barrido: si el asiento se libera al reservarlo otra persona, llega `FREE` y después `HELD`. Los mensajes de un evento llegan en el orden en que ocurrieron. Un cliente solo recibe los de su evento.

**Entre copias:** cada copia está suscrita a Redis y reparte a sus propios clientes. Un cambio hecho en la copia 1 llega a los clientes conectados a la copia 2, y al revés. Si Redis cae, las conexiones siguen abiertas con sus `ping`; el mapa puede quedarse sin actualizar (reservar da 503 `RESERVATIONS_UNAVAILABLE`, como en la [fase 5](fase-5.md)). Al volver Redis, los cambios nuevos vuelven a llegar (puede tardar unos segundos en recuperarse la suscripción; lo ocurrido mientras tanto se pierde, por eso el cliente pide el estado al recibir `ready`).

### Avisos personales (`/api/me/stream`)

401 sin sesión. Solo llegan los de mi cuenta, a todas mis pestañas abiertas y desde cualquier copia. Eventos: `ready`, `ping` (igual que arriba) y:

| Evento | Datos | Cuándo |
|---|---|---|
| `reservation-expired` | `{"reservationId": "…", "eventId": 5}` | Mi reserva caduca. Soltarla yo no avisa |
| `order` | `{"orderId": "…", "status": "PAID", "canRetry": false}` | El pedido cambia a `PAID`, `FAILED`, `EXPIRED` o `REFUNDED`. `canRetry` es `true` solo en el primer rechazo (la reserva ha vuelto) |

Un webhook repetido no avisa dos veces.

### Recomendaciones (`/api/events/{eventId}/recommendations`)

> Desde la fase 11 (casos 76 a 81), una propuesta tampoco cruza un pasillo.

Parámetros: `quantity` (obligatorio, de 1 al límite de compra del evento), `budget` (opcional, máximo para el **total**, mayor que 0), `accessible` (opcional, `false` por defecto) y `limit` (opcional, de 1 a 5, 3 por defecto). Parámetro ausente o inválido: 400 `VALIDATION_ERROR`. Evento inexistente: 404 `EVENT_NOT_FOUND`. Redis caído: 503 `RESERVATIONS_UNAVAILABLE`. No aparta nada. No mira si la venta está abierta (reservar ya lo comprueba).

Respuesta: lista (puede estar vacía) de:

```json
{"zoneId": 12, "zoneName": "Platea", "quantity": 2, "pricePerPlace": "35.00", "total": "70.00",
 "score": 0.812, "seats": [{"id": 101, "row": "B", "number": 5}, {"id": 102, "row": "B", "number": 6}]}
```

`seats` va vacío en zona general. `score` redondeado a 3 decimales.

**Qué se propone:**

- **Zona numerada:** `quantity` asientos libres (ni reservados ni vendidos, de cualquiera) de la **misma fila y con números consecutivos**. Con `accessible=false`, solo asientos que no sean accesibles ni acompañantes (se guardan para quien los necesita). Con `accessible=true`, solo accesibles y sus acompañantes, y cada grupo debe tener al menos un accesible y no puede llevar un acompañante sin su accesible.
- **Zona general:** una propuesta sin asientos si caben `quantity` (`aforo - reservadas - vendidas`). No se proponen con `accessible=true`.
- **Presupuesto:** se descartan las zonas cuyo `precio × quantity` supera `budget` (si es igual, entra).

**Puntuación (0 a 1):**

- `calidadZona = precio de la zona / precio más alto de las zonas del evento` (el precio es el indicador de calidad).
- `delante = 1 - (y medio del grupo - y mínima de la zona) / (y máxima - y mínima)`; 1 si la zona tiene una sola `y`. La `y` menor es la más cercana al escenario.
- `centro = 1 - |x medio del grupo - x central| / (mitad del ancho)`, con `x central = (x mínima + x máxima) / 2` y `mitad del ancho = (x máxima - x mínima) / 2`; 1 si la zona tiene una sola `x`. Mínimos y máximos sobre **todos** los asientos de la zona, estén libres o no.
- Numerada: `0.5 × calidadZona + 0.3 × delante + 0.2 × centro`.
- General: `0.5 × calidadZona + 0.25`.

**Orden y selección:** de mayor a menor puntuación; empate por `zoneId` y después por el menor `id` de asiento. Se toman las mejores propuestas **sin compartir asiento** (una por zona general) hasta `limit`. Como se calcula siempre sobre la disponibilidad real, si alguien se adelanta basta volver a pedirla: la siguiente mejor opción ya viene.

### Aclaraciones surgidas al escribir los tests

- Los errores de los endpoints SSE (404, 503) son `ProblemDetail` aunque el cliente solo acepte `text/event-stream`.
- Un cobro tardío (`REFUNDED`) no cambia el mapa: las plazas ya estaban libres.
- `max-streams` cuenta las dos clases de conexión (mapa y avisos personales) de esa copia. Un rechazo no ocupa sitio.
- El backend nota que un navegador cerró la conexión en el siguiente `ping`, y entonces libera su sitio. Al parar el backend, las conexiones se cierran antes de esperar a las peticiones en curso.
- En las recomendaciones, los asientos de una propuesta vienen por número y puede haber varias propuestas de una misma zona numerada (grupos distintos).

## Casos a probar

Todos por la API HTTP; las conexiones SSE con un servidor real. Salvo que se diga, sin sesión.

### Mapa en tiempo real

1. Evento inexistente o no aprobado: 404 `EVENT_NOT_FOUND`.
2. Se abre sin sesión, con `Content-Type: text/event-stream`, y el primer evento es `ready`.
3. Reservar asientos numerados emite `seats HELD` con la zona y esos asientos.
4. Soltar la reserva emite `seats FREE`.
5. Una reserva que caduca (barrida) emite `seats FREE`.
6. Caducidad perezosa (barrido muy lento): al reservar otra persona el asiento caducado llegan `FREE` y después `HELD`.
7. Pago aprobado emite `seats SOLD` y entre `HELD` y `SOLD` no llega ningún `FREE`.
8. Primer rechazo no emite nada; el segundo emite `seats FREE`.
9. Pedido sin respuesta que caduca emite `seats FREE`.
10. Reserva rechazada por asiento ocupado, ampliar y empezar a pagar no emiten nada.
11. Zona general: reservar emite `places` con `held` = n y `sold` = 0; soltar, `held` = 0; pagar, `held` = 0 y `sold` = n.
12. Un cliente de otro evento no recibe nada.
13. Dos clientes del mismo evento reciben el mismo mensaje.
14. Varias reservas seguidas llegan en orden, una por cada una.
15. `ping` con el intervalo configurado.
16. Con `max-streams` lleno: 503 `TOO_MANY_STREAMS`; al cerrar una conexión se puede abrir otra.
17. **Dos copias:** un cliente en cada copia; una reserva hecha en la copia 1 llega a los dos, y otra hecha en la 2 también.
18. Con Redis pausado, la conexión sigue abierta y recibe `ping`; al volver Redis, los cambios nuevos llegan.

### Avisos personales

19. Sin sesión: 401.
20. Con sesión, el primer evento es `ready`.
21. Mi reserva caduca: llega `reservation-expired` con su `reservationId` y `eventId`.
22. Soltar yo la reserva no avisa.
23. Pago aprobado: `order` `PAID`, `canRetry` `false`.
24. Primer rechazo: `order` `FAILED`, `canRetry` `true`; segundo: `FAILED`, `canRetry` `false`.
25. Pedido sin respuesta: `order` `EXPIRED`; cobro tardío: `REFUNDED`.
26. Webhook repetido: un solo aviso.
27. Dos pestañas de la misma cuenta reciben el aviso.
28. Otra cuenta no recibe mis avisos.
29. **Dos copias:** el pedido se paga en la copia 2 y el aviso llega al cliente conectado a la copia 1.

### Recomendaciones

30. Evento inexistente: 404 `EVENT_NOT_FOUND`.
31. Sin `quantity`, 0, mayor que el límite o no numérico; `budget` 0, negativo o no numérico; `limit` 0 o 6; `accessible` no booleano: 400 `VALIDATION_ERROR`.
32. Funciona sin sesión.
33. Numerada: el grupo tiene `quantity` asientos libres de la misma fila con números consecutivos, y `seats` trae `id`, `row` y `number`.
34. Nunca propone asientos reservados ni vendidos.
35. Si los libres de una fila no son consecutivos, esa fila no se propone.
36. `accessible=false` no propone accesibles ni acompañantes.
37. `accessible=true`, `quantity` 1: un accesible; `quantity` 2: accesible más su acompañante; nunca un acompañante solo, ni zonas generales.
38. Presupuesto: se descartan las zonas que no caben (total igual al presupuesto, entra); sin presupuesto, todas.
39. Puntuación con números hechos a mano: dos zonas con precios distintos y asientos con coordenadas conocidas; se comprueban los `score` y el orden.
40. Más cerca del escenario y más centrado puntúa más (mismo precio).
41. Zona general: propuesta sin asientos si caben; ninguna si lo reservado y vendido ya no deja sitio.
42. `limit`: nunca más de lo pedido; las propuestas no comparten asientos.
43. Empate de puntuación: gana la zona de menor `zoneId`.
44. Siguiente mejor opción: otra cuenta reserva la mejor y la siguiente llamada no la incluye y devuelve la que sigue; al soltarla, reaparece.
45. Sin plazas posibles: `[]` con 200.
46. Pedir recomendaciones no aparta nada (disponibilidad y reservas iguales).
47. Redis pausado: 503 `RESERVATIONS_UNAVAILABLE`.

## Cambios en el código

- Los scripts Lua publican en Redis (`PUBLISH`) en la misma operación atómica que cambia el estado: canal `avail:{eventId}` para el mapa y `user:{accountId}` para los avisos de caducidad. Así ningún cambio se pierde ni se adelanta al estado real.
- Módulo nuevo `realtime`: se suscribe a los canales, lleva las conexiones SSE y ofrece a otros módulos una fachada pública para avisar de pedidos.
- Módulo nuevo `recommendation`: algoritmo y endpoint; lee la disponibilidad de `booking` y los asientos de `catalog`.

## Resultados

- **Tests ciegos:** los escribió un subagente que solo vio este documento y los tests anteriores, no `src/main`. Nada más escribirlos: 224 tests, 212 en rojo y 12 en verde por motivos legítimos (401 que Spring ya daba, 6 tests del propio cliente SSE, 2 de la preparación de dos copias, 1 de catálogo con Redis pausado). Con el código, 216 pasaron a la primera.
- **Tests corregidos tras verlos fallar** (el código seguía la especificación; el error estaba en el test):
  - `MapStreamLazyExpiryTests`: reservaba 5 plazas con límite de compra 4. Ahora 4.
  - `RecommendationAvailabilityTests`: esperaba puntuación 0,85 para la fila B; con la fórmula (y mínima y máxima de la zona) son 0,7.
  - `RecommendationBudgetTests`: suponía una propuesta por zona; puede haber varias de una misma zona.
  - `SeatedRecommendationTests`: comparaba una lista sin ordenar con una ordenada.
  - `MapStreamCapacityTests`: cada test arranca su propio servidor (`@DirtiesContext`), porque una conexión cerrada solo libera su sitio al notarlo el servidor en el siguiente `ping`.
  - `ModularityTests`: la lista fija de módulos pasó de 7 a 9 (`realtime` y `recommendation`).
- **Dos fallos reales del código, arreglados:** al parar el backend esperaba 30 s a las conexiones SSE abiertas (ahora las cierra antes: bajó de 182 s a 25 s la clase de límites), y un `ping` se retrasó 3,7 s porque compartía hilo con las tareas de barrido (ahora `spring.task.scheduling.pool.size=4`).
- **Mutaciones:**
  - PIT sobre `recommendation`: 78 mutantes, 75 muertos (96 %). Quedaban 3: un empate por zona y una regla de acompañantes que los tests no cubrían (se añadieron 2 tests que los matan) y un `sort` equivalente (el catálogo ya devuelve los asientos ordenados).
  - PIT sobre `realtime` no termina en un tiempo razonable (los tests de SSE esperan segundos y los mutantes agotan el tiempo). Se sustituyó por mutaciones a mano, todas muertas: Lua (no anunciar liberaciones, `FREE` antes de `SOLD`, no anunciar `HELD`, no avisar caducidad) y Java (mapa que recibe todos los eventos, avisos a todas las cuentas, límite de conexiones `+1`, `canRetry` siempre verdadero, sin `ping`).
- **Decisiones:** el precio es el indicador de calidad de la zona; los acompañantes y los accesibles no se recomiendan a quien no los necesita; las recomendaciones no miran la apertura de venta.
