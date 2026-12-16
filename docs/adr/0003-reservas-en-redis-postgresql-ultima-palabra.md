# Las reservas viven en Redis y PostgreSQL tiene la última palabra

Muchos compradores compiten a la vez por las mismas plazas, así que las reservas se hacen en Redis con un script atómico (todo o nada). Lo pendiente de pago y lo vendido se guarda en PostgreSQL, cuyas restricciones impiden vender dos veces una plaza aunque Redis pierda datos.

## Opciones consideradas

- **Redis para reservas y PostgreSQL para ventas** (elegida). A favor: rechaza rápido a quien llega tarde, reparte la carga y escala mejor. En contra: hay dos almacenes que mantener de acuerdo.
- **Solo PostgreSQL.** A favor: una sola fuente de verdad y "todo o nada" con una transacción. En contra: toda la competencia por las plazas cae sobre la base de datos.
- **Solo Redis.** Descartada: su replicación es asíncrona y puede perder escrituras ya confirmadas.

## Consecuencias

- Si Redis no responde, se paran las reservas. El catálogo sigue visible.
- Redis guarda en disco cada segundo (AOF).
- Si Redis arranca vacío, carga las plazas vendidas **y las pendientes de pago** antes de aceptar reservas.
- No hay todavía una medición que demuestre que PostgreSQL solo no bastaría. La decisión busca margen de escalado.
