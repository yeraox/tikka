# Fase 11: lista de fallos y mejoras de la v1 (29-12-2026)

Salen de la revisión visual del usuario y de una búsqueda propia en un entorno aislado. Aprobadas el 29-12-2026. El estado de cada punto está en [Estado](#estado).

## Fallos

Todos reproducidos en el navegador o contra la API. «U» son los del usuario y «C» los encontrados después.

| # | Fallo | Causa | Arreglo |
|---|---|---|---|
| U1 | Al soltar la reserva se pierde el filtro y vuelven a salir 2 entradas | Se vuelve a `/plazas` sin los datos del filtro | Guardar el filtro por evento mientras dure la compra. Se pierde igual al caducar la reserva, al fallar el pago y con «Volver» (C1): un solo arreglo |
| U2 | El filtro manda: con 2 entradas no se puede elegir una tercera, y al pulsarla se quita la primera sin avisar | La pantalla exige justo la cantidad del filtro. La API ya admite más | El filtro solo recomienda: se eligen de 1 al límite del evento, y al llegar al límite se avisa |
| U3 | Se envía a revisión un evento con la hora de venta de otro | Solo se comprueba al aprobar | Comprobarlo también al enviar (decisión 1) |
| U4 | Un evento aprobado se puede cambiar sin revisión: nombre, fecha, categoría, límite e incluso precios (probado de 10 a 999 €) | La regla de la fase 8 lo permitía hasta la primera venta | Aprobado = nada editable. La solicitud de cambio es la mejora M5 |
| U5 | Al reabrir la venta aparecen los datos y los precios | Se usa el mismo formulario | Solo el resumen y las horas nuevas |
| U6 | El icono de la persona no cierra el menú con el ratón (con el teclado sí) | Al pulsar, el navegador lo cierra y el botón lo vuelve a abrir | Enlazar el botón con el menú de forma nativa |
| C2 | **Dos eventos aprobados en el mismo recinto a la misma hora** | No hay ninguna regla sobre el recinto | Hace falta la duración del evento (M2) |
| C3 | Un evento ya celebrado se puede «resucitar» cambiándole la fecha | La misma que U4 | Lo cierra U4 |
| C4 | El aviso al administrador dice «menos de 1 hora» y la regla son 30 minutos | Texto antiguo | Corregirlo en los dos idiomas |
| C5 | Un evento en revisión cuya hora de venta ya ha pasado se queda atascado: ni se aprueba ni lo puede corregir el organizador | No se puede retirar de revisión | Botón «Retirar de revisión» |
| C6 | Los borradores no se pueden borrar | No existe la acción | Borrar borradores y rechazados |
| C7 | Al cambiar de recinto, el precio escrito para «Grada Baja» sigue a la vista, pero no se aplica a ninguna sección | Se guarda por nombre de grada, no por recinto | Limpiarlo al cambiar de recinto |
| C8 | Al abrir un evento con precios, «Precio de todas» sale vacío | No se rellena con lo guardado | Mostrarlo si todas las secciones cuestan lo mismo, o «varios precios» |
| C9 | En un evento bloqueado, las horas y el límite están desactivados pero parecen editables | Otro estilo pisa el gris | Corregir el estilo |
| C10 | En un evento aprobado el botón dice «Guardar borrador» | Texto fijo | Desaparece con U4 |
| C11 | En el catálogo, al entrar en un evento y volver se pierden la búsqueda y los filtros | No se guardan en la dirección | Guardarlos en la URL |
| C12 | En el estadio los asientos miran siempre al «Césped», aunque el evento sea un concierto | Depende solo del recinto | Va con M3 |
| C13 | Al reenviar un evento rechazado se borra el motivo: el administrador no ve qué pidió corregir | No hay historial | Va con M8 |
| C14 | Falta el icono de la pestaña (404) | No existe | Añadirlo con el logo |

## Mejoras

Tamaño: S, M o L, comparadas entre sí.

| # | Mejora | Opinión | Tamaño |
|---|---|---|---|
| M1 | Calendario propio con horas en punto y a y media, huecos ocupados en gris y horas recomendadas | Sí. Con ventas de 2 h y 30 min de separación encaja exacto. Los huecos ocupados se muestran sin decir de quién son. Se elige la apertura y el cierre se propone solo | L |
| M2 | Duración estimada del evento | Sí, y la primera: arregla C2 y alimenta el calendario del recinto. Propuesta: más 2 h de margen para montar y desmontar | S |
| M3 | Categorías según el recinto y mapa según la categoría | Sí. Lista de categorías por recinto y, solo en estadio y pabellón, dos montajes: «partido» y «concierto». Montajes libres no: sería el editor de recintos, que está fuera de alcance | L |
| M4 | Mapa del recinto junto a los precios, con la zona resaltada | Sí. El plano ya existe. También al revés: pulsar una zona lleva a su precio | M |
| M5 | Evento aprobado como página de resumen, con cancelar y solicitar un cambio hasta 48 h antes | Sí a la página y a la solicitud, solo antes de la primera apertura. La solicitud lleva un motivo obligatorio que lee el administrador. Cancelar con entradas vendidas las devuelve de forma simulada | L |
| M6 | Fotos propias de los eventos | Galería propia de portadas. Subir archivos queda para la v1.x (fase 14) | S |
| M7 | Inicio del comprador | Sí: próxima entrada con cuenta atrás, a la venta ahora, próximas aperturas y recomendados según lo comprado. El catálogo pasa a «Eventos» | M |
| M8 | Administrador: eventos por estado, historial de revisiones y vista previa | Sí. La vista previa es la misma página que ve el comprador, así nunca se desajustan | L |
| M9 | Panel del administrador | Sí, como portada: contadores que llevan a cada lista, venta en curso y avisos | M |
| M10 | Lista de organizadores con sus eventos y última actividad | Sí. Hay que empezar a guardar el último acceso | M |
| M11 | Pestaña de control del sistema | Sí, y de lo mejor para el portfolio: estado de PostgreSQL y Redis, pagos atascados, devoluciones y las invariantes comprobadas en vivo. Sin gráficas históricas: eso ya lo hace Grafana | M |
| M12 | Filtros del catálogo | Sí: buscador y un panel con categoría, recinto, estado, fechas, precio y orden; los activos, visibles y quitables | M |
| M13 | Perfil | Sí: nombre visible y contraseña (pide la actual y cierra las otras sesiones). El correo no se cambia: sin verificarlo sería un agujero | M |
| M14 | Mis entradas: verlas todas juntas y en un mapa | Sí. Los códigos juntos y grandes para la puerta, y el plano con tus asientos marcados | M |
| M15 | Dónde está el escenario al elegir asiento | Sí: minimapa con tu sección, y los asientos girados según su ángulo al escenario, con números y letras siempre derechos (decidido el 29-12-2026). El tamaño al pulsar no cambia; en móvil, una sección en diagonal ocupa más ancho y habrá que desplazarse más | L |
| M16 | Ver el mapa con la venta sin abrir | Sí, solo consulta. La API ya lo permite | S |
| M17 | Eventos con la venta cerrada | Al final de la lista, y fuera del catálogo a las 24 h. Si se reabre, vuelve. Quien tiene entrada siempre puede entrar | S |

### Propuestas nuevas

| # | Mejora | Tamaño |
|---|---|---|
| P1 | **Varias funciones por evento:** un solo evento en el catálogo con varias fechas, y el comprador elige cuál. Sustituye a «duplicar evento». Se llama «función» porque «sesión» ya es la de compra | L |
| P3 | Añadir la entrada al calendario del móvil o del ordenador (archivo `.ics`, vale para Google, Apple y Outlook) e imprimirla | S |
| P4 | En la página del organizador, el plano del recinto coloreado según lo vendido en cada zona, con entradas e ingresos al pulsarla | M |

Descartada: P2, «avísame cuando abra», porque sin correo no aporta.

## Decisiones (29-12-2026)

1. **Hora de venta:** queda ocupada al enviar a revisión. Se libera si el evento se rechaza o se retira.
2. **Cancelar con entradas vendidas:** sí, con devolución simulada. Se revisará al poner una pasarela real.
3. **Fotos:** galería propia ahora. La subida de archivos está apuntada en la fase 14.
4. **Cambios en un evento aprobado:** se pueden pedir nombre, fecha y precios, nunca el recinto, con un texto obligatorio que explique el porqué. Mientras se revisa, vale lo aprobado.
5. **Chat de soporte:** fuera de la v1. En la fase 14, como consultas al administrador ligadas a un pedido o evento.

6. **Funciones (P1):** una sola venta para todas, algo más larga cuando hay varias: 2 horas más media por cada función extra, 4 como máximo. **Una compra por evento**, aunque tenga varias funciones, con cambio de día si es posible. Hasta 10 funciones, con el mismo recinto, zonas y precios.
7. **P3 y P4** entran en la v1.
8. Los casos 104 a 120 quedan aprobados. Los de los bloques siguientes se escriben aquí antes de programarlos, sin esperar a que se aprueben uno a uno (petición del usuario).

## Orden propuesto

1. **Fallos** que no dependen de mejoras: U1 a U6, C4 a C11 y C14.
2. **Organizador:** M2 (arregla C2), P1, M3, M1, M4 y M5. P1 va pronto porque cambia el modelo de datos.
3. **Administrador:** M8, M9, M10 y M11.
4. **Comprador:** M17, M16, M12, M7, M14, M15 y M13.
5. Propuestas nuevas que se aprueben.

## Estado

Todo hecho el 29-12-2026: los 20 fallos (U1 a U6 y C1 a C14) y las mejoras M1 a M17, P1, P3 y P4. Nada ha quedado aparcado. Comprobaciones y límites conocidos, en [fase-11.md](fase-11.md#sexta-pasada-lista-de-la-v1-29-12-2026).

| Punto | Dónde verlo |
|---|---|
| M1, M2, M3, M4, M6 | Organizador → Nuevo evento |
| M5, U5, P4 | Organizador → un evento aprobado |
| M7 | `/` con la cuenta de comprador |
| M8, M9 | Administrador → Revisión |
| M10 | Administrador → Organizadores |
| M11 | Administrador → Control |
| M12, M17 | `/eventos` |
| M13 | Menú → Mi cuenta |
| M14, P3 | Mis entradas → Ver las entradas juntas |
| M15 | Al elegir asiento en una sección lateral |
| M16 | Un evento sin abrir → Mirar el plano |
| P1 | «El jardín de las luces» (en una base recién creada) → tres fechas y «Cambiar de fecha» en la compra |

## Casos del primer bloque (aprobados)

**Compra**

- **104.** La cantidad, el presupuesto y la accesibilidad elegidos se conservan al soltar la reserva, al caducar, al fallar el pago y al volver a las preferencias.
- **105.** Lo elegido en un evento no pasa a otro, ni a la siguiente persona que inicia sesión.
- **106.** Con 2 entradas en el filtro se pueden elegir desde 1 asiento hasta el límite del evento, y el botón y el total dicen lo elegido.
- **107.** Con el límite alcanzado, pulsar otro asiento no quita ninguno y avisa del máximo.
- **108.** En una zona general la cantidad se cambia ahí mismo, de 1 al límite o a lo que quede libre.
- **109.** El menú de la cuenta se cierra al pulsar otra vez el icono, con ratón, dedo y teclado.
- **110.** La búsqueda y los filtros del catálogo siguen al entrar en un evento y volver, y al compartir la dirección.

**Organizador**

- **111.** No se envía a revisión un evento cuya venta coincida, o quede a menos de 30 minutos, con la de otro aprobado o en revisión. A 30 minutos justos sí. Como borrador se puede guardar.
- **112.** De dos envíos simultáneos para la misma hora, solo entra uno.
- **113.** La hora se libera al rechazar o retirar el evento. Reabrir una venta también respeta las horas que están en revisión.
- **114.** De un evento aprobado no se cambia nada, ni el nombre, antes, durante o después de la venta.
- **115.** Un evento aprobado se ve como resumen, sin formulario. Con la venta terminada solo se piden las horas nuevas.
- **116.** El organizador retira de revisión su evento, que vuelve a borrador, aunque su hora haya pasado. Si a la vez se aprueba, solo vale una de las dos cosas.
- **117.** Se borran borradores y rechazados propios. No se borran los que están en revisión, los aprobados ni los de otro organizador.
- **118.** Al cambiar de recinto no quedan precios del anterior.
- **119.** «Precio de todas» muestra el precio guardado si es el mismo en todas las secciones; si no, dice que hay varios.

**Administrador**

- **120.** El aviso de ventas demasiado juntas dice 30 minutos, en los dos idiomas.

El estilo de los campos desactivados (C9) y el icono de la pestaña (C14) se comprueban a la vista.

### Tests existentes que cambian

Hoy comprueban la regla contraria a los casos 114 y 115:

- `OrganizerEditTests`: los que editan un evento aprobado (nombre, fechas, precios, cierre), que pasan a comprobar que no se puede.
- `LockedBySalesTests`: los de «sin ventas en firme se puede editar». Ya no depende de las ventas.
- `ConcurrentSaleChangesTests` (`anEditWaitsForThePurchaseInCourseAndThenSeesIt`) y `EventCategoryTests` (`withTheSaleOpenTheCategoryIsLocked`): cambia el motivo del rechazo.
- `Organizer.test.tsx` y `SaleWindows.test.tsx`: los textos de «solo puedes cambiar el nombre y la fecha».

La lista completa de tests cambiados está en [fase-11.md](fase-11.md).

## Casos del bloque del organizador

**Duración y recinto (M2)**

- **121.** El evento dura de 15 minutos a 24 horas; si no se dice, 2 horas.
- **122.** No se envía a revisión un evento en un recinto ocupado: entre el final de uno y el principio del otro tiene que haber 2 horas. A 2 horas justas sí. Cuentan los aprobados y los que están en revisión.
- **123.** En otro recinto a la misma hora sí. Un borrador, un rechazado o uno retirado no ocupan el recinto.
- **124.** Al aprobar se vuelve a comprobar. De dos a la vez, solo entra uno.

**Funciones (P1)**

- **125.** Un evento se crea con hasta 10 funciones, sin repetir ni solaparse (30 minutos entre ellas). La venta cierra 1 hora antes de la primera.
- **126.** La venta dura 2 horas con una función, 2 y media con dos… y nunca más de 4.
- **127.** En el catálogo, en la lista del organizador y en la del administrador sale una sola vez, con sus ventas sumadas.
- **128.** Enviar, aprobar, rechazar, retirar, borrar y reabrir valen para todas las funciones a la vez.
- **129.** Cada función ocupa el recinto. Las funciones de un mismo evento comparten la venta; otro evento no puede venderse a la vez.
- **130.** Cada función tiene sus propios asientos libres: vender uno en una fecha no lo quita en otra.
- **131.** Quien ha comprado en una función no compra en otra del mismo evento, ni con peticiones simultáneas. El máximo por tarjeta también es por evento.
- **132.** «Agotado» solo cuando lo están todas las funciones que quedan.

**Cambio de día**

- **133.** Una compra pagada pasa a otra función del mismo evento, con la misma zona y el mismo número de entradas. Las plazas de antes quedan libres y los códigos cambian.
- **134.** Se puede hasta 48 horas antes de las dos funciones. No si la compra no es mía, no está pagada, o la función es de otro evento o la misma.
- **135.** Si alguna plaza nueva está reservada o vendida, no cambia nada. De dos cambios al mismo asiento a la vez, solo entra uno.

**Categorías y montaje (M3)**

- **136.** Cada tipo de recinto admite sus categorías: no hay deporte en un teatro.
- **137.** En un partido no se vende la pista o el césped. El plano pone el campo en el centro, y el escenario en los demás casos.

**Calendario (M1)**

- **138.** El calendario da las horas de venta ocupadas y las del recinto, sin decir de quién son, y sin contar las del evento que se edita.
- **139.** Las horas se eligen en punto o y media; las ocupadas salen en gris; se proponen huecos libres, y al elegir la apertura se propone el cierre.

**Precios con el plano (M4)**

- **140.** Al escribir el precio de una grada se resalta en el plano, y al pulsar una zona del plano se va a su precio.

**Evento aprobado (M5)**

- **141.** Se piden cambios de nombre, fechas y precios con un motivo obligatorio, antes de la primera apertura y a 48 horas o más del evento. Nunca en una venta reabierta. Una petición a la vez.
- **142.** Hasta que se decide vale lo aprobado. Al aceptarla se aplica entera, y si ya no cabe (recinto ocupado, venta abierta) no se acepta. Al rechazarla se ve el motivo.
- **143.** Cancelar un evento aprobado lo quita del catálogo y de la venta, y libera sus horas y su recinto.
- **144.** Al cancelar se devuelven las compras pagadas, una sola vez, y sus entradas dejan de valer. Un pago que llega después también se devuelve. El comprador ve que se canceló.

## Casos del bloque del administrador

- **145.** Historial de cada evento (M8): enviado, aprobado, rechazado con su motivo, retirado, reabierto, cambio pedido, aceptado o rechazado, y cancelado, con quién y cuándo. Reenviar un evento no borra el motivo del rechazo anterior.
- **146.** Los eventos se ven por estado, y los cambios pedidos salen en la revisión. La vista previa enseña cualquier evento como lo verá el comprador, aunque no esté aprobado.
- **147.** Panel (M9): cuántos esperan revisión y cuántos cambios, cuáles se quedarían sin tiempo, la venta en curso, la siguiente, y las entradas e ingresos de hoy.
- **148.** Organizadores (M10): correo, eventos por estado y último acceso. Solo salen organizadores.
- **149.** Control (M11): PostgreSQL y Redis responden y en cuánto, pagos sin respuesta, devoluciones, e invariantes con cuántos casos las rompen. Con Redis caído no se puede consultar, porque las sesiones viven en él: la web lo dice.
- **150.** Todo ello, solo para el administrador.

## Casos del bloque del comprador

- **151.** Los eventos con la venta cerrada van al final y salen del catálogo a las 24 horas; vuelven si se reabren. A su página se sigue pudiendo entrar (M17).
- **152.** El plano se puede mirar antes de que abra la venta, sin elegir nada (M16).
- **153.** El panel filtra por categoría, recinto, estado, fechas y precio, y ordena; cada filtro activo se ve y se quita, y todo va en la dirección (M12).
- **154.** El inicio enseña la próxima entrada con cuenta atrás, lo que está a la venta, las próximas aperturas y recomendados según lo comprado; sin nada de eso, no salen huecos vacíos (M7).
- **155.** Las entradas de una compra se ven todas juntas con su código grande, y el plano marca los asientos (M14).
- **156.** Los asientos giran según su ángulo al escenario, con letras y números derechos, y un minimapa dice qué sección es (M15).
- **157.** El perfil cambia el nombre visible, y la contraseña pidiendo la actual; la nueva cumple las mismas reglas que al registrarse y las otras sesiones se cierran (M13).
- **158.** La entrada se guarda en el calendario con sus horas correctas y se imprime (P3).
- **159.** El organizador ve lo vendido y lo ingresado por zona, en el plano y por función (P4).
- **160.** El organizador elige la portada entre las de la galería; sin elegir, la de su categoría (M6).

**Salidos de PIT**

- **161.** El límite por tarjeta cuenta todas las fechas del evento, también si varias cuentas pagan a la vez con ella en fechas distintas.
- **162.** Si Redis ha perdido los datos, PostgreSQL frena igualmente el cambio a una fecha con la zona llena.
- **163.** Si el comprador cambia de fecha a la vez que el organizador cancela, el pedido acaba siempre devuelto una sola vez y sin entradas.
