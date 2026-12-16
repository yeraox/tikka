# Las plazas se anotan en PostgreSQL antes de cobrar

Al pulsar "Pagar" se guarda el pedido como pendiente, con sus plazas, y solo después se pide el cobro. Así un conflicto se detecta antes de cobrar y no obliga a devolver dinero.

El cobro lo hace una pasarela simulada que responde más tarde con un aviso (webhook), que puede tardar, repetirse o no llegar. Procesar dos veces el mismo aviso no tiene efecto. Al pulsar "Pagar", el temporizador de la reserva se congela hasta que la pasarela responda, con un máximo de 2 minutos:

- **Primer cobro rechazado:** las plazas vuelven a estar reservadas, con el tiempo que quedaba al pulsar "Pagar" y un mínimo de 2 minutos. Hay un único reintento por cuenta y evento, con su propio pedido.
- **Segundo cobro rechazado:** las plazas se liberan y la cuenta puede volver a intentarlo desde cero, ya sin reintento. Desde la v1.1, vuelve al final de la cola. No hay bloqueo por tiempo: si no hay nadie esperando, no perjudica a nadie.
- **Sin respuesta en 2 minutos:** las plazas se liberan, y un cobro que llegue después se reembolsa.

El tope de reintentos existe porque cada uno congela el temporizador: sin él, se podrían retener plazas indefinidamente fallando pagos a propósito.

## Opciones consideradas

- **Anotar antes de cobrar** (elegida). A favor: no se cobra por plazas que no se pueden entregar. En contra: hay un estado intermedio que hay que caducar.
- **Guardar solo al confirmarse el cobro.** A favor: menos estados. En contra: si Redis pierde una reserva, se puede cobrar a dos personas por la misma plaza.
