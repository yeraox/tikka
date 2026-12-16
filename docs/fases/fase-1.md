# Fase 1 · Entrevista de negocio y tecnología

**Estado:** terminada el 14 de diciembre de 2026.

## Qué se hizo

Una entrevista por rondas (skill `grilling`): primero negocio y alcance, después concurrencia y por último tecnología.

## Qué se decidió

**Negocio**

- Venta de entradas con zonas numeradas y zonas generales con aforo.
- Catálogo público y login antes de comprar.
- Límite de entradas por evento, por cuenta y por tarjeta.
- Preferencias antes de entrar a comprar, con recomendación de plazas.
- Reserva de 10 minutos, ampliable una vez 5 minutos.
- Administración de eventos sobre recintos ficticios predefinidos.
- v1: venta robusta. v1.1: cola. v1.x: pasarela en modo de pruebas.

**Tecnología**

- Java 25, Spring Boot 4.2, Maven, monolito modular con Spring Modulith.
- Redis para las reservas; PostgreSQL para lo pendiente de pago y lo vendido.
- SSE para el tiempo real y sesión con cookie para el login.
- JUnit, Testcontainers, k6 y GitHub Actions.
- React con TypeScript. El diseño del front espera a que el back esté estable.

## Dónde quedó escrito

Esta fase no generó documentos propios. Sus decisiones se escribieron en la [fase 2](fase-2.md).

## Git recomendado

Todavía no hay repositorio, así que el primer paso es crearlo. Desde `~/tikka`:

```bash
git init -b main
git add .gitignore skills-lock.json
git commit -m "chore: add gitignore and skills lockfile"

git add CLAUDE.md docs/fases/fase-1.md
git commit -m "docs: add phase 1 summary"
```

Las skills y `skills.zip` quedan fuera por el `.gitignore`.
