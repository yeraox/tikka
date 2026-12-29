# Alcance

Los términos están definidos en el [glosario](../../GLOSSARY.md).

## Objetivo

Proyecto de portfolio para puestos junior (backend, frontend o full stack). Tiene que demostrar:

1. Que no se vende dos veces una plaza bajo concurrencia, con una prueba que lo mida.
2. Que comprar es claro y accesible aun con poco tiempo.

Presupuesto: 0 €.

## Qué hace

- **Inicio** del comprador: su próxima entrada, lo que está a la venta, lo que abre pronto y lo que le puede gustar.
- **Catálogo** público, con filtros que se guardan en la dirección. Un evento con la venta cerrada va al final y sale del catálogo a las 24 horas. Login obligatorio antes de entrar a comprar, con cuentas de demo.
- **Zonas** numeradas y generales en un mismo evento. Cada compra es de una sola zona.
- **Preferencias** antes de entrar: presupuesto, cantidad y si se necesitan asientos accesibles, viendo los precios por zona.
- **Asientos accesibles** para personas con movilidad reducida, marcados en el mapa y filtrables. Se puede añadir el asiento de acompañante contiguo, que es opcional y cuenta para el límite. El comprador lo declara al comprar y muestra la tarjeta o el certificado de discapacidad en la puerta. Tikka no guarda ese documento.
- **Recomendación** de plazas, además de la selección manual. No aparta nada hasta confirmar, y nunca propone asientos a los dos lados de un pasillo.
- **Mapa** en tiempo real.
- **Reserva** de 10 minutos, con aviso y una ampliación de 5. Todas las plazas o ninguna.
- **Venta por turnos** de 2 horas como máximo, que cierran al menos 1 hora antes del evento. Nunca hay dos ventas a la vez y pasan 30 minutos entre una y otra. Si quedan plazas, el organizador abre otro turno de la misma venta.
- **Límite** por evento (4 por defecto), por cuenta y por tarjeta. **Una sola compra** por cuenta y evento, y una reserva activa por cuenta. Tope de peticiones.
- **Pago** simulado con éxito, fallo y sin respuesta. El temporizador se congela mientras responde la pasarela (máximo 2 minutos). Si el cobro se rechaza, se vuelve a la reserva con el tiempo que quedaba (mínimo 2 minutos). Un único reintento por cuenta y evento: con dos rechazos se liberan las plazas. Se puede volver a reservar (desde la v1.1, pasando por el final de la cola).
- **Varias funciones:** un evento puede tener hasta 10 fechas en el mismo recinto y al mismo precio, con una sola venta (2 horas más media por cada fecha extra, 4 como máximo) y **una compra por evento**. El comprador puede cambiar su compra a otra fecha: misma zona y cantidad, si hay plazas y faltan más de 48 horas para las dos.
- **Mis entradas**, cada una con su código; las de una compra se ven juntas, con sus asientos en el plano, y se guardan en el calendario o se imprimen.
- **Mi cuenta:** nombre visible y contraseña. El correo no se cambia.
- **Organizador:** crea y gestiona solo sus propios eventos sobre recintos predefinidos, con precios, aforo, límite, duración, portada y apertura de venta, y los envía a revisión. Desde ese momento no se edita: puede retirarlo de la revisión y, una vez aprobado, pedir un cambio de nombre, fecha o precios explicando el porqué (antes de la primera apertura y a más de 48 horas del evento). También puede cancelarlo antes de que empiece: se devuelve todo, de forma simulada. No hay eventos gratis. Ve sus ventas en total y por zona, sobre el plano. Cada endpoint comprueba el propietario, con tests.
- **Administrador:** aprueba o rechaza eventos y cambios, viendo su historial y la página como la verá el comprador; concede el rol de organizador y controla la venta y el estado del sistema. No se aprueba un evento cuya venta coincida con la de otro evento aprobado o quede a menos de 30 minutos de ella, o cuya apertura ya haya pasado. Un recinto queda ocupado desde 2 horas antes de cada evento hasta 2 horas después.
- **Orden dentro de la v1:** organizador y administrador se hacen después de que la venta funcione. Hasta entonces, los eventos se cargan por script.
- **Recintos** ficticios: teatro, pabellón, estadio pequeño, sala, festival y plaza circular.
- **Idiomas:** interfaz en español e inglés. Móvil primero.

## Versiones

| Versión | Contenido |
|---|---|
| v1 | Venta robusta |
| v1.1 | Cola (sala de espera) |
| v1.x | Pago en modo de pruebas de una pasarela, email verificado, réplica de Redis y prueba apagándolo, fotos propias de los eventos y consultas de soporte |

## Fuera de alcance

Editor de recintos, devoluciones a petición del comprador, reventa, envío de entradas por email y pago real.

## Criterios de éxito de la v1

- 1.000 compradores simultáneos sobre 500 asientos, contra dos copias del backend.
- **0** plazas vendidas dos veces y ninguna zona por encima de su aforo.
- 95 % de las reservas respondidas en menos de 500 ms en local (objetivo provisional).
- El mapa se puede usar con teclado y lector de pantalla, y los estados no dependen solo del color.

## Stack

Java 25, Spring Boot 4.2, Maven, Spring Modulith, Spring Data JPA, Flyway, PostgreSQL, Redis, React con TypeScript, JUnit, Testcontainers, k6, Docker Compose y GitHub Actions.

Errores de la API en formato `ProblemDetail` con un código que el front traduce. Métricas con Spring Actuator.
