# Tikka

Venta de entradas para eventos, con el foco en no vender dos veces la misma plaza y en que comprar sea claro aun con poco tiempo. Entre paréntesis, el nombre de cada término en el código.

## Recintos y eventos

**Recinto** (`Venue`):
El lugar físico, con sus **Zonas**. Se define una vez y lo usan muchos **Eventos**.
_Evitar_: sala, estadio (como término genérico)

**Zona** (`Zone`):
Parte de un **Recinto** con un mismo precio en cada **Evento**. Es numerada o general.
_Evitar_: sector, grada

**Zona numerada** (`SeatedZone`):
**Zona** en la que cada plaza es un **Asiento** concreto.

**Zona general** (`GeneralZone`):
**Zona** sin asientos asignados, limitada por su **Aforo**.
_Evitar_: pista (solo es un ejemplo de zona general)

**Asiento** (`Seat`):
Una plaza identificada por fila y número dentro de una **Zona numerada**.
_Evitar_: butaca, localidad

**Bloque** (`Block`):
Asientos seguidos de una fila sin pasillo en medio. Entre dos bloques hay un pasillo.
_Evitar_: tramo, isla

**Asiento accesible** (`AccessibleSeat`):
**Asiento** adaptado para personas con movilidad reducida. Se puede reservar solo o junto a su **Asiento de acompañante**. El **Comprador** declara que lo necesita y lo acredita en la puerta.
_Evitar_: asiento de minusválidos

**Asiento de acompañante** (`CompanionSeat`):
**Asiento** contiguo a un **Asiento accesible**, para quien acompaña a la persona con movilidad reducida.

**Aforo** (`Capacity`):
Número máximo de **Entradas** que se pueden vender en una **Zona general** para un **Evento**.

**Evento** (`Event`):
Lo que se vende en un **Recinto**, con sus precios, en una o varias **Funciones**.
_Evitar_: concierto, espectáculo, partido

**Función** (`Function`):
Cada una de las fechas de un **Evento**. Todas comparten recinto, precios y venta, y cada una tiene sus plazas. En la base de datos, cada función es una fila de `event`, y `series_id` las une.
_Evitar_: sesión (es la **Sesión de compra**), pase

**Petición de cambios** (`ChangeRequest`):
Lo que un **Organizador** pide cambiar de un **Evento** aprobado, con su motivo. Hasta que un **Administrador** la acepta, vale lo aprobado.

**Cancelar** (`Cancel`):
El **Organizador** anula un **Evento** aprobado. Sus **Pedidos** pagados se reembolsan y sus **Entradas** dejan de valer.

**Apertura de venta** (`SaleOpening`):
Momento a partir del cual se puede crear una **Reserva** para un **Evento**.

**Cierre de venta** (`SaleClosing`):
Momento, siempre anterior al **Evento**, a partir del cual ya no se puede crear una **Reserva**, aunque queden plazas. Lo pone el **Organizador**.

**Turno de venta** (`SaleWindow`):
Las horas entre una **Apertura de venta** y su **Cierre de venta**. Si quedan plazas al cerrar, el **Organizador** puede abrir otro turno de la misma venta.

## Personas

**Comprador** (`Buyer`):
Persona con cuenta que reserva y compra **Entradas**.
_Evitar_: usuario, cliente

**Administrador** (`Admin`):
Persona que aprueba o rechaza **Eventos** y concede el rol de **Organizador**.

**Organizador** (`Organizer`):
Persona que crea y gestiona sus propios **Eventos** y los envía a un **Administrador** para su aprobación.
_Evitar_: promotor

## Compra

**Preferencias** (`Preferences`):
Presupuesto por entrada y cantidad que el **Comprador** indica antes de entrar a elegir.
_Evitar_: filtro

**Recomendación** (`Recommendation`):
Plazas que se proponen según las **Preferencias**. No quedan apartadas para nadie.

**Sesión de compra** (`Checkout`):
Tiempo que tiene un **Comprador** para elegir y pagar en un **Evento** desde que entra a comprar. Su **Reserva** caduca con ella.

**Reserva** (`Reservation`):
Plazas apartadas temporalmente para un **Comprador**, todas de la misma **Zona**. Caduca si no se paga.
_Evitar_: bloqueo, hold, carrito

**Pedido** (`Order`):
Un intento de pagar una **Reserva**. Puede acabar pagado, fallido, caducado o reembolsado. Si falla, la misma **Reserva** puede dar lugar a otro **Pedido**.
_Evitar_: compra, transacción

**Pago** (`Payment`):
El cobro que se le pide a la pasarela por un **Pedido**.

**Entrada** (`Ticket`):
Derecho de acceso a un **Evento**, con un código único. Nace de un **Pedido** pagado.
_Evitar_: boleto, ticket (en textos en español)

**Límite por evento** (`PurchaseLimit`):
Máximo de **Entradas** de un **Evento** para una misma cuenta o tarjeta. La cuenta las compra de una vez: hay una sola compra por **Evento**.

**Cola** (`WaitingRoom`):
Sala de espera que regula cuántos **Compradores** entran a comprar a la vez. Llega en la v1.1.
_Evitar_: fila
