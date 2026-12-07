# Architecture Decision Records (ADRs) — API Gateway (Entrega 3)

---

## ADR-001: Adopción de API Gateway con Spring Cloud Gateway (Reactivo)

- **Estado:** Aceptado (Entrega 3)
- **Contexto:** En el Taller 13 los clientes debían conocer los puertos individuales de cada microservicio (`:8082` Validation, `:8083` Question, `:8084` Lifecycle). Esto acopla los clientes a la topología interna, dificulta aplicar políticas transversales (seguridad, CORS, límites de tráfico) y complica la evolución o escalado independiente de los servicios.
- **Decisión:** Incorporar el módulo `api-gateway` usando **Spring Cloud Gateway (WebFlux / Netty)** sobre Java 17 y Spring Boot 3.4.5, exponiendo el puerto único `:8080` hacia el exterior y enrutando:
  - `/api/preguntas/**` → `question-service:8083`
  - `/api/validaciones/**` → `validation-service:8082`
  - `/api/revisiones/**` → `lifecycle-service:8084`
- **Tácticas y patrones aplicados:**
  - *Patrón API Gateway / Fachada de microservicios* (Modificabilidad y encapsulamiento).
  - *I/O no bloqueante basado en eventos (Netty)* (Escalabilidad ante alta concurrencia).
  - *Externalización de configuración* mediante variables de entorno (`QUESTION_SERVICE_URL`, `VALIDATION_SERVICE_URL`, `LIFECYCLE_SERVICE_URL`) (Deployability).
- **Consecuencias:**
  - (+) Los clientes no cambian aunque cambien puertos, réplicas o rutas internas.
  - (+) Mantiene coherencia tecnológica con el stack Maven / Spring Boot 3.4.5 del proyecto.
  - (-) Introduce un salto de red adicional (mitigado por arquitectura reactiva no bloqueante con latencia de milisegundos) y requiere alta disponibilidad en producción.

---

## ADR-002: Autenticación y Autorización Centralizada con Keycloak (OAuth2 / OIDC JWT) en el Borde

- **Estado:** Aceptado (Entrega 3)
- **Contexto:** La Entrega 3 exige incorporar seguridad (autenticación, autorización e integridad) utilizando los patrones de **Keycloak**. Replicar validación de tokens y tablas de autorización en cada microservicio duplicaría lógica y aumentaría la superficie de error.
- **Decisión:** Configurar `api-gateway` como **OAuth2 Resource Server** (`GatewaySecurityConfig`) activable mediante `APP_SECURITY_ENABLED=true` o el perfil Spring `keycloak`:
  1. Valida la firma criptográfica RS256 y vigencia del JWT contra el *JWK Set* de Keycloak (`KEYCLOAK_JWK_SET_URI`) y opcionalmente el emisor (`KEYCLOAK_ISSUER_URI`).
  2. Traduce los claims estándar de Keycloak (`realm_access.roles` y `resource_access.<client>.roles`) a autoridades `ROLE_*` mediante `KeycloakRealmRoleConverter`.
  3. Aplica control de acceso basado en roles (**RBAC**) por ruta y verbo HTTP (`DOCENTE`, `REVISOR`, `ADMIN`).
  4. Sanitiza cabeceras entrantes `X-Auth-*` y propaga solo la identidad verificada (`X-Auth-Subject`, `X-Auth-User`, `X-Auth-Roles`) mediante `AuthHeaderPropagationFilter`.
  5. Mantiene el modo `APP_SECURITY_ENABLED=false` (`PermissiveSecurityConfig`) para pruebas locales sin Keycloak activo.
- **Tácticas y patrones aplicados:**
  - *Authenticate Actors / Authorize Actors* (OAuth2 Resource Server + RBAC).
  - *Token Translation / Claims Propagation* (`KeycloakRealmRoleConverter` + `AuthHeaderPropagationFilter`).
  - *Maintain Data Integrity / Anti-Spoofing* (depuración de cabeceras `X-Auth-*` externas y cabeceras HTTP `X-Content-Type-Options`, `X-Frame-Options`, `Referrer-Policy`, `Cache-Control`).
- **Consecuencias:**
  - (+) Un único punto de control criptográfico y de políticas RBAC.
  - (+) Respuestas estandarizadas JSON `401` y `403`.
  - (-) Si se exponen puertos internos directamente sin firewall de red en producción, un atacante interno podría intentar saltarse el Gateway; en despliegue productivo los puertos `8082–8084` deben permanecer únicamente internos en la red Docker/VPC.

---

## ADR-003: Resiliencia y Control de Tráfico con Circuit Breaker (Resilience4j) y Rate Limiting

- **Estado:** Aceptado (Entrega 3)
- **Contexto:** Al escalar a cientos de miles de usuarios o ante caídas de `question-service`, `validation-service` o `lifecycle-service`, las peticiones acumuladas pueden agotar conexiones y provocar fallos en cascada.
- **Decisión:** Integrar dos mecanismos en cada ruta del Gateway:
  1. **Circuit Breaker + Fallback (`Resilience4j`):** Configurado con ventana deslizante de 10 llamadas, umbral de fallo del 50 %, estado abierto de 10 s y timeout de 8 s, incluyendo códigos HTTP `500/502/503/504`. Ante fallo o apertura, redirige a `FallbackController` (`/fallback/{service}`) devolviendo `503 Service Unavailable` estructurado en JSON.
  2. **Rate Limiting (`RateLimitGatewayFilterFactory`):** Implementa algoritmo *Token Bucket* por usuario autenticado (o IP cliente si es anónimo), configurable vía `RATE_LIMIT_CAPACITY`, `RATE_LIMIT_REFILL_TOKENS` y `RATE_LIMIT_REFILL_PERIOD_SECONDS`, respondiendo `429 Too Many Requests` + `Retry-After`.
- **Tácticas y patrones aplicados:**
  - *Circuit Breaker & Graceful Degradation / Fallback* (Disponibilidad).
  - *Throttle / Rate Limiting* (Escalabilidad y protección contra picos/DoS).
- **Consecuencias:**
  - (+) Falla rápido cuando un servicio está degradado y evita sobrecargar bases de datos o colas.
  - (+) El Rate Limiter en memoria funciona sin dependencias externas en escala pequeña (`< 50` usuarios).
  - (-) Para escala mediana/grande con múltiples réplicas de `api-gateway`, se debe sustituir el almacenamiento en memoria del Token Bucket por un backend compartido (Redis `RequestRateLimiter`), lo cual ya queda previsto como evolución sin cambiar las rutas.

---

## ADR-004: Observabilidad Transversal y Despliegue Contenerizado Multiescala

- **Estado:** Aceptado (Entrega 3)
- **Contexto:** Al introducir un Gateway delante de tres microservicios y RabbitMQ, depurar errores distribuidos y desplegar en distintas escalas requiere trazabilidad unificada y empaquetado estándar.
- **Decisión:**
  1. Implementar `CorrelationIdGlobalFilter` para generar/propagar `X-Correlation-Id` en cada petición y respuesta, registrando método, ruta, estado HTTP y latencia en ms.
  2. Empaquetar `api-gateway` con Dockerfile multi-stage (`maven:3.9.9-eclipse-temurin-17` → `eclipse-temurin:17-jdk-jammy`, usuario no-root `10001`), healthcheck en `/actuator/health` y servicio declarado en `docker-compose.yml` sobre la red `saberpro-net`.
- **Tácticas y patrones aplicados:**
  - *Distributed Tracing / Correlation ID* (Testabilidad y Observabilidad).
  - *Containerization / Immutable Infrastructure* (Deployability para escalas pequeña, mediana y grande).
- **Consecuencias:**
  - (+) Permite rastrear de principio a fin una solicitud entre cliente, Gateway y microservicios.
  - (+) Despliegue reproducible con `docker compose up -d --build --wait`.
