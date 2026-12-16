# PostgreSQL como base de datos

Los pedidos, las entradas y el catálogo necesitan transacciones y restricciones de unicidad fiables, así que usamos PostgreSQL, también en desarrollo y en las pruebas.

## Opciones consideradas

- **PostgreSQL** (elegida). A favor: transacciones, restricciones, muy usado en ofertas de trabajo. En contra: necesita Docker en local.
- **H2 para empezar.** A favor: arranque inmediato. En contra: no se comporta igual ante bloqueos y concurrencia, y las pruebas podrían engañar.
- **MySQL.** Válida. No aporta ventaja aquí.
