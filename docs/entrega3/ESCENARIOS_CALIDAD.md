# Escenarios de Calidad — Entrega 3 (Enfoque API Gateway y Ecosistema)

Los escenarios siguen la estructura estándar de atributos de calidad (**Fuente → Estímulo → Artefacto → Entorno → Respuesta → Medida de respuesta**).

---

## 1. Escenarios de Seguridad (Autenticación, Autorización e Integridad)

| ID | Atributo | Fuente | Estímulo | Artefacto | Entorno | Respuesta | Medida de respuesta |
|---|---|---|---|---|---|---|---|
| **ESC-SEC-01** | Seguridad (Autenticación) | Cliente HTTP / App Web | Envía una petición `POST /api/preguntas` sin token Bearer o con JWT expirado/inválido | `api-gateway` (`GatewaySecurityConfig`) | Operación normal con perfil `keycloak` (`app.security.enabled=true`) | El Gateway rechaza la petición antes de enrutarla a `question-service`, validando la firma contra el JWK Set de Keycloak | 100 % de peticiones sin JWT válido reciben `HTTP 401 Unauthorized` en formato JSON en `< 50 ms` y nunca alcanzan los microservicios internos |
| **ESC-SEC-02** | Seguridad (Autorización / RBAC) | Usuario autenticado con rol `REVISOR` | Intenta ejecutar `POST /api/preguntas` o `POST /api/validaciones/preguntas` (operación exclusiva de `DOCENTE`/`ADMIN`) | `api-gateway` (`KeycloakRealmRoleConverter` + `SecurityWebFilterChain`) | Operación normal con Keycloak activo | El Gateway extrae `realm_access.roles` del JWT y deniega el acceso por falta de privilegios | 100 % de peticiones fuera del rol permitido responden `HTTP 403 Forbidden` en JSON con `correlationId` |
| **ESC-SEC-03** | Seguridad (Integridad / Anti-suplantación) | Atacante / cliente manipulado | Envía cabeceras falsificadas `X-Auth-Roles: ROLE_ADMIN` y `X-Auth-User: admin` en la petición HTTP | `api-gateway` (`AuthHeaderPropagationFilter`) | Operación normal o de pruebas | El Gateway elimina toda cabecera `X-Auth-*` entrante antes de enrutar y solo inyecta las derivadas del JWT validado | 0 % de cabeceras `X-Auth-*` externas llegan al microservicio destino; las cabeceras de respuesta incluyen `X-Content-Type-Options: nosniff` y `X-Frame-Options: DENY` |

---

## 2. Escenarios de Modificabilidad (Proveedores de BD, Mensajería y Clientes)

| ID | Atributo | Fuente | Estímulo | Artefacto | Entorno | Respuesta | Medida de respuesta |
|---|---|---|---|---|---|---|---|
| **ESC-MOD-01** | Modificabilidad (Clientes) | Equipo frontend / nuevo cliente móvil | Se reorganizan los puertos internos o rutas físicas de `question-service` (`:8083`) o se divide un microservicio nuevo | `api-gateway` (`application.yml` rutas) y clientes externos | Evolución en tiempo de desarrollo/despliegue | Los clientes siguen consumiendo únicamente `http://gateway:8080/api/...`; solo se actualiza la URI destino o predicado en el Gateway | `0` líneas modificadas en los clientes; cambio de enrutamiento en `< 15 min` vía configuración/variables de entorno |
| **ESC-MOD-02** | Modificabilidad (Base de datos) | Equipo de arquitectura | Se reemplaza H2 por PostgreSQL o un adaptador NoSQL en `question-service` | `PreguntaRepositoryPort` e infraestructura de `question-service` | Tiempo de compilación / despliegue | Se implementa un nuevo adaptador de salida y se selecciona por `app.repository` sin alterar dominio ni API Gateway | `0` cambios en `domain/`, `application/` y `api-gateway` |
| **ESC-MOD-03** | Modificabilidad (Mensajería) | Equipo de infraestructura | Se sustituye RabbitMQ por Apache Kafka o Azure Service Bus para eventos de revisión | `NotificacionRevisionPort` y adaptadores AMQP | Tiempo de compilación / despliegue | Se implementa el nuevo adaptador detrás del puerto de notificación sin afectar el contrato HTTP expuesto por el API Gateway | `0` cambios en clientes ni en las rutas de `api-gateway` |

---

## 3. Escenarios de Escalabilidad (Crecimiento a cientos de miles de usuarios)

| ID | Atributo | Fuente | Estímulo | Artefacto | Entorno | Respuesta | Medida de respuesta |
|---|---|---|---|---|---|---|---|
| **ESC-ESC-01** | Escalabilidad (Concurrencia reactiva) | Cientos de miles de usuarios concurrentes (picos de lectura/creación en convocatorias Saber PRO) | Incremento sostenido de peticiones HTTP simultáneas hacia `/api/preguntas` y `/api/revisiones` | `api-gateway` (Netty / WebFlux no bloqueante) | Producción bajo alta carga | El Gateway atiende conexiones con event-loop asíncrono sin bloquear hilos por petición y escala horizontalmente tras un balanceador L7 | Latencia p95 agregada por el Gateway `< 30 ms`; escalamiento lineal al añadir réplicas stateless |
| **ESC-ESC-02** | Escalabilidad / Disponibilidad (Protección de sobrecarga) | Ráfaga anómala de tráfico o abuso de un cliente | Un cliente supera el umbral configurado (`capacity` / `refillTokens`) por minuto | `api-gateway` (`RateLimitGatewayFilterFactory`) | Pico de tráfico | El Gateway aplica algoritmo Token Bucket por usuario/IP, devolviendo `429 Too Many Requests` con `Retry-After` y protegiendo la BD de los microservicios | 100 % de exceso de tráfico contenido en el borde sin degradar los microservicios internos |
| **ESC-ESC-03** | Escalabilidad / Resiliencia (Aislamiento de fallos) | Microservicio `validation-service` o `question-service` saturado o caído | Tasa de fallas > 50 % o timeout > 8 s | `api-gateway` (Resilience4j `CircuitBreaker` + `FallbackController`) | Degradación parcial del sistema | El Circuit Breaker abre el circuito durante `10 s` y responde `503 Service Unavailable` inmediato desde `/fallback/*` sin agotar conexiones | Tiempo de fallo rápido `< 20 ms` con circuito abierto; recuperación automática vía estado *Half-Open* |

---

## 4. Escenarios de Deployability (Despliegue a Pequeña, Mediana y Gran Escala)

| Escala | Usuarios concurrentes | Escenario (Estímulo y Entorno) | Respuesta arquitectónica | Medida de respuesta |
|---|---|---|---|---|
| **Pequeña** | `< 50` usuarios concurrentes | Despliegue académico o piloto institucional en un solo servidor / laptop de desarrollo con Docker Engine | Se ejecuta `docker compose up -d --build` con 1 réplica de `api-gateway` (`:8080`), `question-service`, `validation-service`, `lifecycle-service`, `rabbitmq`, `keycloak` (opcional por perfil) y rate limiter en memoria | Instalación completa desde clon limpio con `1` comando en `< 5 minutos`, consumo RAM `< 2 GB` |
| **Mediana** | `50 – 10.000` usuarios concurrentes | Despliegue en campus universitario o entorno multi-nodo (Docker Swarm / VM cluster) | Se despliegan `2–4` réplicas de `api-gateway` detrás de un reverse proxy (NGINX/HAProxy), rate limiting distribuido con Redis, bases de datos PostgreSQL dedicadas y broker RabbitMQ con persistencia | Despliegue reproducible mediante variables de entorno (`QUESTION_SERVICE_URL`, `RATE_LIMIT_*`, `SPRING_PROFILES_ACTIVE=keycloak`) con cero cambios de código y `downtime < 30 s` en *rolling update* |
| **Grande** | `> 10.000` usuarios concurrentes (cientos de miles de usuarios registrados) | Despliegue nacional en Kubernetes / nube pública durante jornadas masivas Saber PRO | `api-gateway` corre como *Deployment* stateless con *Horizontal Pod Autoscaler (HPA)* (escalado por CPU/RPS), Ingress TLS, Redis Cluster para rate limiting global, Keycloak en alta disponibilidad y clúster de mensajería | Auto-escalado de réplicas del Gateway en `< 60 s` ante picos de carga; disponibilidad `>= 99.9 %` y despliegue automatizado vía CI/CD (`Helm` / manifiestos Docker) |
