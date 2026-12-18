# Fase 4 · Catálogo y cuentas

**Estado:** casos de prueba pendientes de aprobar. Todavía no hay código.

## API

| Endpoint | Acceso | Qué hace |
|---|---|---|
| `GET /api/events` | Público | Lista de eventos |
| `GET /api/events/{id}` | Público | Detalle, con zonas y precios |
| `POST /api/auth/register` | Público | Crea una cuenta de comprador |
| `POST /api/auth/login` | Público | Abre sesión |
| `POST /api/auth/logout` | Con sesión | Cierra sesión |
| `GET /api/auth/me` | Con sesión | Quién soy y con qué rol |

## Dónde se prueba

En un solo sitio: **la API HTTP, con PostgreSQL y Redis reales** (Testcontainers), sin mocks.

- **Detecta:** fallos en controladores, seguridad, consultas, migraciones y sesiones.
- **No detecta:** problemas del navegador (fase 10) ni de rendimiento (fase 9).

Los eventos de cada test los prepara el propio test. No depende de los datos de demo.

## Casos a aprobar

### Catálogo

1. Sin iniciar sesión, puedo ver la lista de eventos.
2. Solo salen los eventos aprobados: ni borradores, ni en revisión, ni rechazados.
3. Los eventos que ya han pasado no salen.
4. La lista va ordenada por fecha, el más próximo primero.
5. Un evento cuya venta aún no ha abierto sí sale, con su fecha de apertura.
6. El detalle muestra recinto y zonas, cada una con su tipo (numerada o general) y su precio en ese evento.
7. Dos eventos en el mismo recinto pueden tener precios distintos para la misma zona.
8. Pedir el detalle de un evento que no existe da 404.
9. Pedir por id el detalle de un evento no aprobado da 404, igual que si no existiera.

### Registro

10. Con email nuevo y contraseña válida, se crea la cuenta.
11. La cuenta nueva es siempre de comprador, aunque en la petición mande `"role": "ADMIN"`.
12. Con un email ya registrado, da 409.
13. `Ana@mail.com` y `ana@mail.com` son el mismo email.
14. Dos registros simultáneos con el mismo email crean una sola cuenta.
15. Un email con formato inválido da 400.
16. Una contraseña de menos de 8 caracteres da 400.
17. Ninguna respuesta devuelve la contraseña ni su hash.

### Login y sesión

18. Con email y contraseña correctos, entro y `me` devuelve mi email y mi rol.
19. Con contraseña incorrecta, da 401.
20. Con un email que no existe, da la **misma** respuesta que con contraseña incorrecta, para no revelar quién tiene cuenta.
21. Sin sesión, `me` da 401.
22. Tras hacer logout, la cookie anterior ya no sirve.
23. Al hacer login cambia el identificador de sesión (contra *session fixation*).
24. La cookie de sesión es `HttpOnly` y `SameSite=Lax`.
25. Un `POST` sin token CSRF da 403.

### Errores

26. Los errores 400, 401, 403, 404 y 409 llegan como `ProblemDetail`, con un código que el front pueda traducir.

## Orden de trabajo

1. Catálogo (casos 1-9).
2. Registro (10-17).
3. Login y sesión (18-25).
4. Errores (26), comprobándolos según aparezca cada uno.
5. Datos de demo, solo con el perfil `demo`.

Un test, verlo fallar, el código que lo pone en verde, y al siguiente.
