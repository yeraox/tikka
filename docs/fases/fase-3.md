# Fase 3 · Esqueleto del proyecto

**Estado:** terminada el 16 de diciembre de 2026.

## Qué se hizo

- `backend/`: Spring Boot 4.2.0 con Java 25, un paquete por módulo y pruebas de límites con Spring Modulith 2.2.0.
- `frontend/`: plantilla de Vite con React y TypeScript, sin tocar (el diseño espera al back).
- `compose.yaml`: PostgreSQL 18 y Redis 8 con AOF cada segundo.
- `.github/workflows/ci.yml`: pruebas del backend, y lint y build del frontend.
- `CLAUDE.md` con reglas y comandos.

## Qué se comprobó

- [x] El backend compila y `ModularityTests` pasa (2 pruebas).
- [x] El frontend pasa lint y build.
- [x] `./mvnw verify`: 3 pruebas en verde, incluido el arranque con PostgreSQL y Redis reales (Testcontainers).
- [x] `docker compose up -d` levanta los dos servicios, y la app arranca contra ellos (`/actuator/health` responde 200).
- [ ] CI en verde: se verá con el primer push.

## Git recomendado

Desde `~/tikka`:

```bash
git add backend
git commit -m "chore: scaffold spring boot backend with modulith modules"

git add frontend
git commit -m "chore: scaffold react frontend with vite"

git add compose.yaml
git commit -m "chore: add docker compose for postgres and redis"

git add .github
git commit -m "ci: add backend and frontend workflow"

git add CLAUDE.md docs/fases
git commit -m "docs: add phase 3 summary and project rules"

git push
```
