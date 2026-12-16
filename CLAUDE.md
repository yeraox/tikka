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

## Testing

Es primordial. **Siempre que se toque algo de tests (escribir, cambiar, borrar o planear), invoca antes la skill `tdd`.**

En todo el proyecto:

- Antes del código, pasa al usuario los casos a probar en español, sacados del alcance, y espera a que los apruebe.
- Cada test se ve fallar antes de escribir el código que lo pone en verde.
- Un test existente no se cambia, desactiva ni borra para que pase el código sin avisar al usuario y explicarle por qué.

Además, en reservas y pagos:

- Los tests los escribe un subagente que solo ve la especificación y la interfaz pública, nunca la implementación.
- Mutation testing con PIT antes de cerrar la fase.
- La prueba de k6 termina comprobando invariantes directamente en la base de datos: 0 asientos duplicados y ninguna zona por encima del aforo (excepción deliberada a no verificar por canal lateral).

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
