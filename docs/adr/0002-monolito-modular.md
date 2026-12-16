# Monolito modular, con la administración como un módulo más

El backend es una sola aplicación Spring Boot organizada por funcionalidad, con los límites entre módulos verificados con Spring Modulith. La administración es un módulo con rol propio, no un servicio aparte.

## Opciones consideradas

- **Monolito modular** (elegida). A favor: un despliegue, una base de datos, transacciones simples y poca memoria. En contra: no se puede escalar cada parte por separado.
- **Admin como microservicio.** A favor: practicar comunicación entre servicios. En contra: trabaja sobre los mismos eventos y zonas que la venta, así que habría que compartir base de datos o sincronizarla. No mejora la seguridad, que la dan los roles y las pruebas.

Si más adelante se extrae un servicio, la primera candidata es la cola.
