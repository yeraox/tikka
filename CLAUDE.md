App de venta de entradas tipo Ticketmaster, proyecto de portfolio.

## Cómo responder

Es primordial usar pocos tokens. Sé claro y conciso, solo lo importante. Lo que ya esté escrito en un documento no se repite en la respuesta: basta con la ruta del archivo.

## Reglas

- Git lo maneja el usuario. Solo puedes ejecutar `git status`.
- Al terminar una fase: resumen en `docs/fases/` con los `git add` y commits recomendados (en inglés, Conventional Commits) y actualizar `docs/fases/README.md`.
- Código en inglés, documentación en español, interfaz en español e inglés.
- El diseño del frontend no se toca hasta que el backend esté estable.
- Presupuesto 0 €: nada de servicios de pago.

## Técnicas

- Monolito modular: un paquete por funcionalidad bajo `com.tikka`, límites verificados por `ModularityTests`.
- Reservas en Redis con script atómico. PostgreSQL tiene la última palabra y se anota antes de cobrar.
- El esquema solo cambia con migraciones de Flyway.
- Errores de la API en `ProblemDetail`.
- Pruebas de integración con Testcontainers, nunca con H2.

## Comandos

- Servicios: `docker compose up -d`
- Backend: `cd backend && ./mvnw verify` (necesita Docker), `./mvnw spring-boot:run`
- Frontend: `cd frontend && npm run dev | lint | build`

## Dónde está cada cosa

- Alcance: `docs/plan/01-alcance.md`
- Arquitectura: `docs/plan/02-arquitectura.md`
- Decisiones: `docs/adr/`
- Vocabulario del dominio: `GLOSSARY.md`
- Fases: `docs/fases/README.md`
