# Arquitectura

Decisiones en [`docs/adr/`](../adr/). Términos en el [glosario](../../GLOSSARY.md).

## Piezas

```mermaid
flowchart LR
    B[Navegador<br/>React]

    subgraph app["Backend Spring Boot (2 copias)"]
        direction TB
        CAT[catalog]
        ACC[account]
        BOOK[booking]
        ORD[order]
        PAY[payment<br/>pasarela simulada]
        ORGZ[organizer]
        ADM[admin]
    end

    R[(Redis<br/>reservas, sesiones,<br/>límites, pub/sub)]
    P[(PostgreSQL<br/>catálogo, pedidos,<br/>entradas)]

    B -->|REST| app
    app -.->|SSE| B
    BOOK --> R
    ACC --> R
    ACC --> P
    CAT --> P
    ORGZ --> P
    ADM --> P
    ORD --> P
    ORD --> BOOK
    ORD --> PAY
    PAY -.->|webhook| ORD
```

Con dos copias hace falta un balanceador delante (en `docker compose`, por ejemplo Nginx).

## Modelo de datos (PostgreSQL)

Las reservas **no** están aquí: viven en Redis.

```mermaid
erDiagram
    ACCOUNT ||--o{ PURCHASE_ORDER : crea
    ACCOUNT ||--o{ EVENT : organiza
    VENUE ||--|{ ZONE : tiene
    ZONE ||--o{ SEAT : contiene
    VENUE ||--o{ EVENT : acoge
    EVENT ||--|{ EVENT_ZONE : ofrece
    ZONE ||--o{ EVENT_ZONE : "se vende como"
    EVENT_ZONE ||--o{ PURCHASE_ORDER : recibe
    PURCHASE_ORDER ||--o{ SEAT_CLAIM : ocupa
    SEAT ||--o{ SEAT_CLAIM : "ocupado por"
    PURCHASE_ORDER ||--o{ TICKET : genera
    EVENT ||--o{ PURCHASE_COUNTER : limita

    ACCOUNT {
        bigint id PK
        string email UK
        string password_hash
        string role "BUYER, ORGANIZER o ADMIN"
    }
    VENUE {
        bigint id PK
        string name
    }
    ZONE {
        bigint id PK
        bigint venue_id FK
        string name
        string type "SEATED o GENERAL"
    }
    SEAT {
        bigint id PK
        bigint zone_id FK
        string row_label
        int number
        float x
        float y
        boolean accessible "movilidad reducida"
        bigint companion_seat_id FK "solo en accesibles"
    }
    EVENT {
        bigint id PK
        bigint venue_id FK
        bigint organizer_id FK
        string name
        timestamp starts_at
        timestamp sale_opens_at
        string status
        int purchase_limit
    }
    EVENT_ZONE {
        bigint id PK
        bigint event_id FK
        bigint zone_id FK
        decimal price
        int capacity "solo GENERAL"
        int claimed "pendientes mas vendidas"
    }
    PURCHASE_ORDER {
        bigint id PK
        bigint account_id FK
        bigint event_zone_id FK
        string reservation_id "un solo pedido pendiente por reserva"
        int quantity
        string status
        timestamp pay_deadline
        string card_fingerprint
        decimal total
    }
    SEAT_CLAIM {
        bigint event_id PK "unico junto a seat_id"
        bigint seat_id PK
        bigint order_id FK
    }
    TICKET {
        bigint id PK
        bigint order_id FK
        bigint seat_id FK "vacio en GENERAL"
        string code UK
    }
    PURCHASE_COUNTER {
        bigint event_id PK
        string subject_type PK "ACCOUNT o CARD"
        string subject_id PK
        int tickets
    }
```

Protecciones en la base de datos:

- `PURCHASE_ORDER` tiene un índice único parcial sobre `reservation_id` para los pedidos pendientes. Pulsar "Pagar" dos veces no crea dos cobros, y tras un rechazo sí se puede crear otro pedido.
- `SEAT_CLAIM` es único por evento y asiento.
- `EVENT_ZONE.claimed` solo sube si no supera `capacity`.
- `PURCHASE_COUNTER` solo sube si no supera el límite, así dos pagos a la vez con la misma tarjeta no lo saltan.

Las filas de `SEAT_CLAIM` se borran y los contadores bajan cuando un pedido falla o caduca.

## Flujo de compra

```mermaid
sequenceDiagram
    actor C as Comprador
    participant A as Backend
    participant R as Redis
    participant P as PostgreSQL
    participant G as Pasarela simulada

    C->>A: Confirmar plazas
    A->>R: Script: libres, aforo y límite
    alt Alguna no está disponible
        R-->>A: Rechazada
        A-->>C: Aviso y siguiente mejor opción
    else Todas libres
        R-->>A: Reserva de 10 minutos
        A-->>C: Reservado
        C->>A: Pagar
        A->>R: Sigue viva? Guardar tiempo restante y congelar (máx. 2 min)
        A->>P: Pedido PENDIENTE y plazas
        alt Conflicto o límite superado
            P-->>A: Rechazado
            A->>R: Liberar
            A-->>C: No se ha cobrado nada
        else Anotado
            A->>G: Cobrar (clave = id del pedido)
            G-->>A: Aceptado, respuesta más tarde
            A-->>C: Procesando
            G->>A: Webhook con el resultado
            alt Éxito
                A->>P: PAGADO y crear entradas
                A->>R: Marcar vendidas
                A-->>C: Entradas (SSE)
            else Primer rechazo
                A->>P: FALLIDO y borrar plazas pendientes
                A->>R: Reanudar con el tiempo guardado (mín. 2 min)
                A-->>C: Pago rechazado, puedes reintentar (SSE)
            else Segundo rechazo
                A->>P: FALLIDO y borrar plazas pendientes
                A->>R: Liberar
                A-->>C: Pago rechazado, plazas liberadas (SSE)
            end
        end
    end
```

Si la reserva ya había caducado al pulsar "Pagar", se avisa y no se crea el pedido.

## Dos compradores a por el mismo asiento

```mermaid
sequenceDiagram
    actor Ana
    actor Luis
    participant A1 as Backend 1
    participant A2 as Backend 2
    participant R as Redis

    par
        Ana->>A1: Confirmar A-12
    and
        Luis->>A2: Confirmar A-12
    end
    A1->>R: Script de reserva
    A2->>R: Script de reserva
    Note over R: Redis ejecuta los scripts de uno en uno
    R-->>A1: Reservado para Ana
    R-->>A2: Ocupado
    A1-->>Ana: 10 minutos para pagar
    A2-->>Luis: Ya no está libre
    R--)A2: pub/sub: A-12 ocupado
    A2--)Luis: SSE: actualiza el mapa
```

## Estados de una plaza numerada

```mermaid
stateDiagram-v2
    [*] --> Libre
    Libre --> Reservada: confirmar
    Reservada --> Libre: caduca o se suelta
    Reservada --> Pendiente: pagar
    Pendiente --> Vendida: cobro correcto
    Pendiente --> Reservada: primer rechazo
    Pendiente --> Libre: segundo rechazo o sin respuesta
    Vendida --> [*]
```

## Estados de un pedido

```mermaid
stateDiagram-v2
    [*] --> Pendiente
    Pendiente --> Pagado: cobro correcto
    Pendiente --> Fallido: cobro rechazado
    Pendiente --> Caducado: sin respuesta en 2 min
    Caducado --> Reembolsado: llega un cobro tarde
    Pagado --> [*]
    Fallido --> [*]
    Reembolsado --> [*]
```

El paso de `Pendiente` a otro estado se hace con una actualización condicional, para que el webhook y la tarea de caducidad no se pisen.

## Estados de un evento

```mermaid
stateDiagram-v2
    [*] --> Borrador: el organizador lo crea
    Borrador --> EnRevision: enviar a revisión
    EnRevision --> Rechazado: el admin lo rechaza
    Rechazado --> EnRevision: corregir y reenviar
    EnRevision --> Aprobado: el admin lo aprueba
    Aprobado --> [*]
```

## Recorrido de pantallas

Solo el recorrido, sin diseño visual. Sirve para saber qué tiene que dar la API.

```mermaid
flowchart TD
    CAT[Catálogo] --> EV[Evento: precios por zona<br/>y cuenta atrás de venta]
    EV --> LOG{Sesión iniciada?}
    LOG -->|No| LG[Login o registro]
    LG --> PREF
    LOG -->|Sí| PREF[Preferencias: presupuesto, cantidad<br/>y accesibilidad]
    PREF --> MAP[Mapa y recomendaciones]
    MAP -->|Confirmar| RES[Reserva con temporizador]
    RES -->|Caduca o suelta| MAP
    RES -->|Pagar| PROC[Procesando pago]
    PROC -->|Éxito| MIS[Mis entradas]
    PROC -->|Primer rechazo| RES
    PROC -->|Segundo rechazo o sin respuesta| MAP
```
