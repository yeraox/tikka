# Fases de Tikka

Control general del proyecto. Las fases 1 a 3 están acordadas; de la 4 en adelante son una propuesta que se ajustará al llegar.

## Diseño y arranque

- [x] **1. Entrevista de negocio y tecnología.** [Resumen](fase-1.md)
- [x] **2. Documentación:** glosario, ADRs, diagramas, alcance y riesgos. [Resumen](fase-2.md)
- [x] **3. Esqueleto del proyecto:** Spring Boot, React con Vite, `docker compose` con PostgreSQL y Redis, CI y `CLAUDE.md` completo. [Resumen](fase-3.md)

## v1: venta robusta

- [ ] **4. Catálogo y cuentas:** recintos, eventos cargados por script, registro y login.
- [ ] **5. Reservas:** script atómico en Redis, zonas numeradas y generales, asientos accesibles, caducidad y pruebas de concurrencia. *Es la fase de más riesgo.*
- [ ] **6. Pedidos y pago:** pasarela simulada, webhook, reintento, límites y "Mis entradas".
- [ ] **7. Tiempo real y recomendaciones:** SSE, preferencias y algoritmo de recomendación.
- [ ] **8. Organizador y administrador:** roles, creación de eventos y aprobación.
- [ ] **9. Prueba de carga:** k6 contra dos copias del backend y criterios de éxito del [alcance](../plan/01-alcance.md).
- [ ] **10. Frontend:** primero las directrices de diseño, después las pantallas. Móvil primero, accesible, español e inglés.
- [ ] **11. Cierre de la v1:** README en dos idiomas, resultados de k6 y vídeo de la demo.

## Después de la v1

- [ ] **12. v1.1:** cola (sala de espera).
- [ ] **13. v1.x:** pasarela en modo de pruebas, email verificado, réplica de Redis y prueba apagándolo.

## Primer push

1. Hacer los commits de la [fase 1](fase-1.md) y la [fase 2](fase-2.md).
2. Commit de este documento:
   ```bash
   git add docs/fases/README.md
   git commit -m "docs: add project phases tracker"
   ```
3. Crear en GitHub un repo `tikka` **vacío** (sin README, `.gitignore` ni licencia) y subir:
   ```bash
   git remote add origin <url-del-repo>
   git push -u origin main
   ```
