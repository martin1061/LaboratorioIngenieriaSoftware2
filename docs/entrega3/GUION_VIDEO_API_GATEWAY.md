# Guion de Sustentación — Parte API Gateway (Duración sugerida: 2:15 min)

> En el video grupal (máximo 10 minutos entre todos los integrantes), esta intervención cubre el **diseño, programación, despliegue y pruebas del API Gateway**.

---

## Minuto 0:00 – 0:35 | Diseño y Atributos de Calidad (Diapositiva / Diagrama C4)
- *"Hola, yo estuve a cargo del componente **API Gateway** de nuestra arquitectura de microservicios para el Banco de Preguntas Saber PRO."*
- *"En la entrega anterior los clientes se conectaban directamente a los puertos 8082, 8083 y 8084. Para la Entrega 3 implementamos un **API Gateway reactivo con Spring Cloud Gateway y Netty** en el puerto **8080**, actuando como punto único de entrada."*
- *"Con esto respondemos a los cuatro atributos de calidad pedidos:*
  1. ***Modificabilidad:** desacopla a los clientes de los puertos o cambios internos de los microservicios.*
  2. ***Seguridad:** valida tokens JWT de **Keycloak** (OAuth2 Resource Server), aplica autorización RBAC por rol (`DOCENTE`, `REVISOR`, `ADMIN`) y elimina cabeceras `X-Auth-*` falsificadas.*
  3. ***Escalabilidad:** al ser reactivo no bloqueante soporta alta concurrencia y protege el backend con **Rate Limiting** (Token Bucket, HTTP 429).*
  4. ***Disponibilidad y Deployability:** integra **Circuit Breaker** con Resilience4j (HTTP 503 controlado) y corre en **Docker** listo para escalar de pocos usuarios a miles."*

## Minuto 0:35 – 1:25 | Programación (Recorrido rápido en el IDE)
Mostrar en pantalla estos 4 archivos clave (10 segundos cada uno):
1. `api-gateway/src/main/resources/application.yml` y `application-keycloak.yml`:
   - Mostrar las rutas `/api/preguntas/**`, `/api/validaciones/**` y `/api/revisiones/**`, el filtro `RateLimit` y el `CircuitBreaker` con `fallbackUri`.
2. `GatewaySecurityConfig.java` y `KeycloakRealmRoleConverter.java`:
   - Mostrar cómo se valida el JWT de Keycloak, cómo se extraen los roles de `realm_access.roles` y las reglas `hasAnyRole("DOCENTE", "REVISOR", "ADMIN")`.
3. `AuthHeaderPropagationFilter.java` y `CorrelationIdGlobalFilter.java`:
   - Mostrar cómo se limpian cabeceras externas para evitar suplantación (*spoofing*) y cómo se genera `X-Correlation-Id` para trazabilidad.
4. `RateLimitGatewayFilterFactory.java` y `FallbackController.java`:
   - Mostrar el Token Bucket (`429 Too Many Requests`) y el fallback JSON (`503 Service Unavailable`).

## Minuto 1:25 – 2:15 | Despliegue Docker y Demostración en Vivo
1. Mostrar `api-gateway/Dockerfile` (multi-stage Maven + Temurin 17, usuario no-root `10001`) y el servicio `api-gateway` en `docker-compose.yml` en la red `saberpro-net`.
2. Ejecutar en terminal:
   - Pruebas automatizadas del Gateway:
     ```bash
     mvn -pl api-gateway test
     ```
     *(Mostrar que pasan las pruebas de enrutamiento, Circuit Breaker 503, Rate Limit 429 y seguridad Keycloak 401/403/201).*
   - Levantar contenedores y probar el flujo completo entrando únicamente por `http://localhost:8080`:
     ```bash
     docker compose up -d --build --wait
     python3 scripts/smoke_test_gateway.py
     ```
   - *(Opcional si ya integraron Keycloak con el grupo)*: mostrar primero una petición sin token devolviendo `401 Unauthorized` y luego con el token de Keycloak (`DOCENTE`) devolviendo `201 Created` a través del puerto `8080`.
- *"Con esto garantizamos un punto de entrada seguro, resiliente, trazable y fácilmente desplegable. Le doy paso a mi compañero para presentar [Keycloak / Puertos y Adaptadores / Persistencia]."*
