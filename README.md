# 🎟️ Tikka

**English** · [Español](README.es.md)

Tikka is a ticketing platform in the style of Ticketmaster, built around two goals:

- **Never sell the same seat twice**, even with a thousand people competing for it at once.
- **Make buying clear and accessible**, even when the clock is ticking.

> 🚧 **Status:** design finished, development about to start. See the [roadmap](docs/fases/README.md) (in Spanish).

## Planned features

- Numbered seats and general admission zones in the same event
- Temporary seat reservations with a countdown
- Live seat map
- Seat recommendations based on your budget and group size
- Accessible seats, with an optional companion seat
- Simulated payment gateway with asynchronous webhooks
- Buyer, organizer and admin roles, with event approval
- Mobile first, in Spanish and English
- Virtual waiting room (v1.1)

## Tech stack

| Area | Technology |
|---|---|
| Backend | Java 25, Spring Boot 4.2, Spring Modulith, Maven |
| Database | PostgreSQL, Spring Data JPA, Flyway |
| Reservations, sessions, pub/sub | Redis |
| Real time | Server-Sent Events |
| Frontend | React, TypeScript, Vite |
| Testing | JUnit, Testcontainers, k6 |
| Infrastructure | Docker Compose, GitHub Actions |

## How it works

```mermaid
flowchart LR
    A[Pick seats] --> B[Atomic reservation<br/>in Redis]
    B --> C[Pending order<br/>in PostgreSQL]
    C --> D[Charge]
    D -->|Approved| E[Tickets issued]
    D -->|Declined once| B
    D -->|Declined twice<br/>or no response| F[Seats released]
```

Redis decides quickly who gets a seat. PostgreSQL has the final word: seats are recorded there **before** charging, and its constraints prevent a double sale even if Redis loses data.

## Success criteria for v1

- 1,000 concurrent buyers competing for 500 seats, against two backend instances
- 0 seats sold twice
- p95 reservation latency under 500 ms, locally (provisional target)

## Documentation

Written in Spanish:

- [Scope](docs/plan/01-alcance.md)
- [Architecture and diagrams](docs/plan/02-arquitectura.md)
- [Risks](docs/plan/03-riesgos.md)
- [Architecture decision records](docs/adr/)
- [Domain glossary](GLOSSARY.md)
