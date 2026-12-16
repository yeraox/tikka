# SSE para actualizar el mapa en tiempo real

El navegador envía las reservas con peticiones HTTP normales y recibe los cambios de disponibilidad por SSE. Entre las dos copias del backend, los cambios se reparten con pub/sub de Redis.

## Opciones consideradas

- **SSE** (elegida). A favor: basta con enviar del servidor al navegador, va sobre HTTP y el navegador reconecta solo. En contra: con HTTP/1.1 el navegador limita las conexiones por dominio, así que en producción conviene HTTP/2.
- **WebSocket.** A favor: un único canal en los dos sentidos. En contra: hay que resolver reconexión, seguridad y errores a mano. Se reconsidera si cada clic en un asiento pasara a bloquearlo.
- **Consultar cada pocos segundos.** A favor: lo más simple. En contra: el mapa va con retraso y genera muchas peticiones.
