# Fases de Tikka

Control general del proyecto. Lee la descripción de cada fase antes de empezarla. De la 4 en adelante se puede ajustar al llegar.

## Estado

**Diseño y arranque**

- [x] [1. Entrevista de negocio y tecnología](#1-entrevista-de-negocio-y-tecnología)
- [x] [2. Documentación](#2-documentación)
- [x] [3. Esqueleto del proyecto](#3-esqueleto-del-proyecto)

**v1: venta robusta**

- [x] [4. Catálogo y cuentas](#4-catálogo-y-cuentas)
- [x] [5. Reservas](#5-reservas)
- [x] [6. Pedidos y pago](#6-pedidos-y-pago)
- [x] [7. Tiempo real y recomendaciones](#7-tiempo-real-y-recomendaciones)
- [x] [8. Organizador y administrador](#8-organizador-y-administrador)
- [x] [9. Prueba de carga](#9-prueba-de-carga)
- [x] [10. Frontend](#10-frontend) · MVP de la interfaz
- [ ] [11. Revisión y mejoras de la v1](#11-revisión-y-mejoras-de-la-v1) · en curso la [séptima pasada](fase-11.md#séptima-pasada-lo-siguiente-a-hacer)
- [ ] [12. Cierre de la v1](#12-cierre-de-la-v1)

**Después de la v1**

- [ ] [13. v1.1: cola](#13-v11-cola)
- [ ] [14. v1.x: mejoras](#14-v1x-mejoras)

---

## 1. Entrevista de negocio y tecnología

Decidir qué es Tikka antes de escribir nada: qué puede hacer cada persona, qué queda fuera y con qué tecnologías se construye.

**Resultado:** [fase-1.md](fase-1.md)

## 2. Documentación

Dejar por escrito lo decidido, con sus porqués: vocabulario del dominio, decisiones técnicas (ADRs), diagramas, alcance y riesgos.

**Resultado:** [fase-2.md](fase-2.md)

## 3. Esqueleto del proyecto

Un proyecto vacío que ya compila, arranca y se prueba solo: backend, frontend, PostgreSQL y Redis en Docker, y CI.

**Resultado:** [fase-3.md](fase-3.md)
## 4. Catálogo y cuentas

**Qué es.** Lo mínimo para que exista algo que comprar y alguien que lo compre.

**Qué se hace.**
- Primeras tablas, con migraciones de Flyway: recintos, zonas, eventos, precios por zona y cuentas. Los asientos llegan en la fase 5.
- API pública para listar eventos y ver el detalle de uno, con sus zonas y precios.
- Registro, login y logout, con sesión en Redis y protección CSRF.
- Datos de demo (perfil `demo`): tres recintos ficticios, seis eventos y cuentas de prueba.

**Qué vas a aprender.** Flyway, Spring Security con sesiones y tests de integración con Testcontainers.

**Qué no entra.** Reservar, comprar, crear eventos desde la app.

**Terminada cuando** puedes registrarte, iniciar sesión y consultar los eventos de demo por la API, con todos los tests en verde.

**Detalle:** [fase-4.md](fase-4.md)

## 5. Reservas

**Qué es.** El corazón del proyecto y la fase de más riesgo: apartar asientos mientras mucha gente intenta lo mismo a la vez.

**Qué se hace.**
- Tablas de asientos (con su acompañante y accesibilidad) y asientos en los datos de demo.
- Script atómico en Redis: comprueba disponibilidad, aforo y límites, y reserva todo o nada.
- Zonas numeradas (asientos concretos) y generales (contador de aforo).
- Caducidad a los 10 minutos, ampliación única de 5 y soltar la reserva.
- Hasta 2 reservas activas por cuenta, en eventos distintos (desde la fase 11, una). Nada antes de la apertura de venta.
- Asientos accesibles, con acompañante opcional.
- Comportamiento si Redis se cae o arranca vacío.
- Tope de peticiones contra bots.

**Qué vas a aprender.** Redis desde cero, scripts Lua, condiciones de carrera y cómo probarlas.

**Qué no entra.** Cobrar y el mapa en tiempo real.

**Terminada cuando** muchos hilos a por el mismo asiento dan siempre un único ganador, y PIT confirma que los tests detectan fallos.

## 6. Pedidos y pago

**Qué es.** Convertir una reserva en entradas sin cobrar de más ni vender dos veces ([ADR 0004](../adr/0004-anotar-el-pedido-antes-de-cobrar.md)).

**Qué se hace.**
- Pedido pendiente en PostgreSQL antes de cobrar, con sus restricciones de seguridad.
- Pasarela simulada que responde por webhook: aprueba, rechaza o no contesta.
- Temporizador congelado durante el cobro, un reintento y reembolso si el cobro llega tarde.
- Límite por cuenta y por tarjeta.
- "Mis entradas", cada una con su código.
- Tarea que detecta y corrige desacuerdos entre Redis y PostgreSQL.

**Qué vas a aprender.** Idempotencia, webhooks, transacciones y máquinas de estados.

**Qué no entra.** Dinero real o una pasarela externa.

**Terminada cuando** todos los caminos (éxito, rechazo, doble rechazo, sin respuesta, webhook repetido o tardío) están probados, con PIT pasado.

## 7. Tiempo real y recomendaciones

**Qué es.** Lo que hace que elegir asiento sea cómodo.

**Qué se hace.**
- SSE: los cambios de disponibilidad llegan al navegador, también con dos copias del backend (pub/sub de Redis).
- Liberación de reservas caducadas con aviso.
- Preferencias: presupuesto, cantidad y accesibilidad.
- Algoritmo que recomienda plazas, y siguiente mejor opción si alguien se adelanta.

**Qué vas a aprender.** Server-Sent Events, pub/sub y diseño de un algoritmo de puntuación.

**Qué no entra.** Dibujar el mapa (fase 10).

**Terminada cuando** dos clientes conectados a copias distintas ven los cambios del otro.

**Detalle:** [fase-7.md](fase-7.md)

## 8. Organizador y administrador

**Qué es.** Dejar de cargar eventos por script.

**Qué se hace.**
- Organizador: crea y edita solo sus eventos, y los envía a revisión.
- Administrador: aprueba o rechaza, y concede el rol de organizador.
- Reglas: aperturas de venta separadas al menos 1 hora (desde la fase 11, ventas de 2 horas sin coincidir), y nada de cambiar precios o zonas con la venta abierta.

**Qué vas a aprender.** Autorización por rol y por propietario (evitar IDOR).

**Qué no entra.** Editor de recintos y cancelación de eventos.

**Terminada cuando** hay tests de que ningún rol puede hacer lo que no le toca, ni tocar eventos ajenos.

**Detalle:** [fase-8.md](fase-8.md)

## 9. Prueba de carga

**Qué es.** Demostrar con números lo que promete el proyecto.

**Qué se hace.**
- Dos copias del backend detrás de un balanceador, en `docker compose`.
- k6 con 1.000 compradores sobre 500 asientos.
- Comprobación final en la base de datos: 0 dobles ventas y ninguna zona por encima del aforo.
- Ajustar lo que no llegue y anotar máquina, configuración y resultados.

**Qué vas a aprender.** Pruebas de carga, percentiles y encontrar cuellos de botella.

**Terminada cuando** se cumplen los [criterios de éxito](../plan/01-alcance.md#criterios-de-éxito-de-la-v1), o está documentado cuál no y por qué.

**Detalle:** [fase-9.md](fase-9.md)

## 10. Frontend

**Qué es.** La cara de Tikka, con el backend ya estable.

**Qué se hace.**
- Primero, directrices de diseño (colores, tipografía, componentes), aprobadas por ti.
- Después, las pantallas del [recorrido](../plan/02-arquitectura.md#recorrido-de-pantallas), móvil primero.
- Mapa de asientos en SVG, usable con teclado y lector de pantalla.
- Español e inglés.
- Pantallas de organizador y administrador.

**Qué vas a aprender.** Accesibilidad, SVG interactivo, i18n y consumir SSE desde React.

**Terminada cuando** se puede comprar una entrada de principio a fin desde un móvil, y también solo con teclado.

## 11. Revisión y mejoras de la v1

**Qué es.** Repaso de todo lo visto en la app (fallos, permisos por rol, navegación y personalidad de las pantallas) y las mejoras que entran en la v1.

**Resultado:** [fase-11.md](fase-11.md). **Lista de fallos y mejoras, hecha:** [fase-11-lista.md](fase-11-lista.md)

## 12. Cierre de la v1

**Qué es.** Dejarlo listo para que lo vea un reclutador en dos minutos.

**Qué se hace.**
- README con capturas, cómo arrancarlo y resultados de k6, en dos idiomas.
- Vídeo corto de la demo.
- Repaso de seguridad y limpieza. Obligatorio antes de publicar (sale de la auditoría de la fase 11): quitar las claves con valor por defecto, limitar los intentos de inicio de sesión y marcar la cookie como `Secure` detrás de un proxy con HTTPS.
- Valorar si algún plan gratuito aguanta publicarla en internet.

**Terminada cuando** alguien que no conoce el proyecto puede clonarlo y arrancarlo siguiendo el README.

## 13. v1.1: cola

**Qué es.** La sala de espera para las aperturas de venta con mucha gente.

**Qué se hace.**
- Cola en Redis que deja entrar a un número controlado de compradores a la vez.
- Posición en la cola en tiempo real.
- Vuelta al final de la cola tras dos cobros rechazados.

**Terminada cuando** una prueba de carga muestra que un pico de gente no llega de golpe a las reservas y que se respeta el orden.

## 14. v1.x: mejoras

Independientes entre sí, en el orden que apetezca:

- Pasarela real en modo de pruebas.
- Email verificado al registrarse.
- Réplica de Redis, y prueba apagándolo en plena carga.
- Comparar el rendimiento de reservar en Redis frente a solo PostgreSQL.
- **Subir fotos propias de los eventos** (decidido el 29-12-2026: en la v1 solo hay galería de portadas). Incluye límite de tamaño, comprobar que es una imagen, dónde guardarlas sin coste y que el administrador las revise.
- **Soporte:** consultas al administrador ligadas a un pedido o a un evento, con respuesta dentro de la app. No es un chat en directo.
