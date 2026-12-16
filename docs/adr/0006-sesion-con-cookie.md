# Sesión con cookie, guardada en Redis

El login usa una sesión de servidor identificada por una cookie segura. La sesión se guarda en Redis para que cualquiera de las copias del backend pueda atender la petición.

## Opciones consideradas

- **Sesión con cookie** (elegida). A favor: se puede revocar al momento y el navegador no guarda un token accesible desde JavaScript. En contra: hay que protegerse de CSRF y, si Redis cae, no se puede iniciar sesión.
- **JWT.** A favor: no necesita estado en el servidor y aparece en muchas ofertas. En contra: cuesta revocarlo y no aporta nada con un único front propio.
