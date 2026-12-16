# Riesgos y preguntas abiertas

## Pre-mortem: es dentro de seis meses y Tikka no ha salido bien

| Por qué | Cómo lo evitamos |
|---|---|
| La v1 era demasiado grande y no se terminó | Construir por cortes que funcionen de punta a punta. Primero una zona numerada, sin recomendación ni admin |
| El back se alargó y no hay nada que enseñar | Fecha límite por hito y una pantalla mínima pronto |
| Redis y PostgreSQL quedaron en desacuerdo | PostgreSQL manda. Una tarea compara ambos y corrige Redis. Pruebas que fuerzan el fallo |
| Redis era nuevo y el script de reserva tenía fallos | Primera tarea: probar ese script solo, con concurrencia real |
| La prueba de carga no convence | Anotar máquina, versiones y configuración. k6 compite por la CPU con la aplicación |
| El mapa del estadio va lento en el móvil | Elegir zona primero y dibujar solo sus asientos |
| Nadie prueba la demo porque solo corre en local | Vídeo corto y resultados en el README |
| Las cuentas múltiples saltan el límite | Riesgo aceptado en la v1: límite por tarjeta y tope de peticiones |
| Un organizador modifica eventos de otro | Comprobar el propietario en cada endpoint, con tests |

## Preguntas abiertas

Ninguna por ahora.

## Interpretaciones a confirmar

Ninguna por ahora.
