# 🎟️ Tikka

[English](README.md) · **Español**

Tikka es una plataforma de venta de entradas al estilo de Ticketmaster, con dos objetivos:

- **No vender nunca dos veces el mismo asiento**, aunque mil personas compitan por él a la vez.
- **Que comprar sea claro y accesible**, incluso con el reloj corriendo.

> 🚧 **Estado:** diseño terminado, desarrollo a punto de empezar. Ver las [fases](docs/fases/README.md).

## Funcionalidades previstas

- Asientos numerados y zonas de entrada general en un mismo evento
- Reserva temporal de asientos con cuenta atrás
- Mapa de asientos en tiempo real
- Recomendación de asientos según tu presupuesto y cuántos sois
- Asientos para movilidad reducida, con acompañante opcional
- Pasarela de pago simulada con webhooks asíncronos
- Roles de comprador, organizador y administrador, con aprobación de eventos
- Móvil primero, en español e inglés
- Sala de espera virtual (v1.1)

## Tecnologías

| Área | Tecnología |
|---|---|
| Backend | Java 25, Spring Boot 4.2, Spring Modulith, Maven |
| Base de datos | PostgreSQL, Spring Data JPA, Flyway |
| Reservas, sesiones, pub/sub | Redis |
| Tiempo real | Server-Sent Events |
| Frontend | React, TypeScript, Vite |
| Pruebas | JUnit, Testcontainers, k6 |
| Infraestructura | Docker Compose, GitHub Actions |

## Cómo funciona

```mermaid
flowchart LR
    A[Elegir asientos] --> B[Reserva atómica<br/>en Redis]
    B --> C[Pedido pendiente<br/>en PostgreSQL]
    C --> D[Cobro]
    D -->|Aprobado| E[Entradas emitidas]
    D -->|Primer rechazo| B
    D -->|Segundo rechazo<br/>o sin respuesta| F[Asientos liberados]
```

Redis decide rápido quién se queda un asiento. PostgreSQL tiene la última palabra: los asientos se anotan ahí **antes** de cobrar, y sus restricciones impiden una doble venta aunque Redis pierda datos.

## Criterios de éxito de la v1

- 1.000 compradores simultáneos compitiendo por 500 asientos, contra dos copias del backend
- 0 asientos vendidos dos veces
- 95 % de las reservas respondidas en menos de 500 ms, en local (objetivo provisional)

## Documentación

- [Alcance](docs/plan/01-alcance.md)
- [Arquitectura y diagramas](docs/plan/02-arquitectura.md)
- [Riesgos](docs/plan/03-riesgos.md)
- [Decisiones técnicas (ADRs)](docs/adr/)
- [Glosario del dominio](GLOSSARY.md)
