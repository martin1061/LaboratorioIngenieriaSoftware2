# Actualización del SAD (Software Architectural Document) — Sección API Gateway

Este documento contiene el material técnico y los diagramas listos para integrarse al **SAD** de la **Entrega 3**.

---

## 1. Rol del API Gateway en la Arquitectura

El **API Gateway** (`api-gateway`, puerto `:8080`) actúa como **punto único de entrada** (*Single Entry Point*) para todos los clientes externos (aplicación web, clientes móviles, Postman/Thunder Client). Centraliza las preocupaciones transversales de seguridad, control de tráfico, tolerancia a fallos y observabilidad, evitando que los microservicios internos expongan directamente su topología o dupliquen lógica de autenticación JWT.

### Responsabilidades principales
1. **Enrutamiento dinámico:** Redirige las peticiones HTTP hacia `question-service` (`:8083`), `validation-service` (`:8082`) y `lifecycle-service` (`:8084`).
2. **Autenticación y Autorización (Keycloak):** Valida tokens JWT emitidos por Keycloak (OAuth2/OIDC), mapea roles del realm/cliente (`DOCENTE`, `REVISOR`, `ADMIN`) y aplica control de acceso por ruta y método HTTP.
3. **Integridad y Anti-Suplantación:** Limpia cabeceras `X-Auth-*` manipuladas por clientes e inyecta identidad verificada (`X-Auth-Subject`, `X-Auth-User`, `X-Auth-Roles`), además de cabeceras de endurecimiento HTTP.
4. **Resiliencia:** Aplica **Circuit Breaker** (Resilience4j) con respuestas *Fallback* `503` y **Rate Limiting** (*Token Bucket*) con respuestas `429`.
5. **Trazabilidad:** Genera o propaga el identificador `X-Correlation-Id` y registra la latencia de cada petición.

---

## 2. Diagramas C4 Actualizados (Mermaid)

### 2.1 C4 Nivel 1 — Contexto del Sistema (con Seguridad y Gateway)

```mermaid
flowchart LR
    docente["Docente / Autor<br/>Persona"]
    revisor["Revisor / Evaluador<br/>Persona"]
    admin["Administrador<br/>Persona"]
    keycloak["Keycloak IdP<br/>OAuth2 / OIDC"]
    sistema["Banco de Preguntas Saber PRO<br/>Sistema de Microservicios + API Gateway"]

    docente -->|"1. Inicia sesión y obtiene JWT"| keycloak
    revisor -->|"1. Inicia sesión y obtiene JWT"| keycloak
    docente -->|"2. Crear y enviar preguntas (HTTPS + JWT)"| sistema
    revisor -->|"2. Consultar preguntas y revisiones (HTTPS + JWT)"| sistema
    admin -->|"2. Administración y monitoreo"| sistema
    sistema -.->|"Valida firma JWK Set"| keycloak
```

### 2.2 C4 Nivel 2 — Contenedores (con API Gateway)

```mermaid
flowchart TB
    cliente["Cliente HTTP / Web / Thunder Client"]
    kc["Keycloak :8180<br/>Identidad OAuth2 / OIDC"]

    subgraph net["Red Docker: saberpro-net"]
        gw["api-gateway :8080<br/>Spring Cloud Gateway (Netty)<br/>JWT, RBAC, RateLimit, CircuitBreaker"]
        q["question-service :8083<br/>Spring Boot / Hexagonal DDD"]
        v["validation-service :8082<br/>Spring Boot / Bean Validation"]
        l["lifecycle-service :8084<br/>Spring Boot / RabbitListener"]
        rmq["RabbitMQ :5672 / :15672<br/>Cola pregunta.revisar.queue + DLQ"]
        qdb[("H2 / PostgreSQL<br/>Preguntas")]
        ldb[("H2 / PostgreSQL<br/>Comprobantes")]

        gw -->|"REST /api/preguntas/**"| q
        gw -->|"REST /api/validaciones/**"| v
        gw -->|"REST /api/revisiones/**"| l
        q -->|"REST validar contenido"| v
        q -->|"JPA / Puerto Repo"| qdb
        q -->|"AMQP evento revisión"| rmq
        rmq -->|"Consume evento"| l
        l -->|"JPA"| ldb
    end

    cliente -->|"HTTP :8080 + Bearer JWT"| gw
    gw -.->|"JWK Set (OIDC)"| kc
```

### 2.3 C4 Nivel 3 — Componentes Internos del API Gateway

```mermaid
flowchart TB
    req["Petición HTTP Entrante :8080"] --> cors["GlobalCORS + SecurityWebFilterChain<br/>Keycloak JWT + RBAC"]
    cors --> corr["CorrelationIdGlobalFilter<br/>X-Correlation-Id + Log Latencia"]
    corr --> secHdr["SecurityHeadersGlobalFilter<br/>nosniff, DENY, no-store"]
    secHdr --> authProp["AuthHeaderPropagationFilter<br/>Limpia X-Auth-* e inyecta identidad JWT"]
    authProp --> rate["RateLimitGatewayFilterFactory<br/>Token Bucket por Usuario/IP (429)"]
    rate --> cb["Resilience4j CircuitBreaker<br/>Timeout 8s + Status 5xx"]
    cb -->|Circuito Cerrado| route["Netty Routing Proxy<br/>question / validation / lifecycle"]
    cb -->|Circuito Abierto / Fallo| fb["FallbackController<br/>HTTP 503 JSON"]
```

---

## 3. Diagrama de Secuencia — Flujo Autenticado y Tolerante a Fallos

```mermaid
sequenceDiagram
    autonumber
    participant C as Cliente (Docente)
    participant KC as Keycloak
    participant GW as API Gateway (:8080)
    participant Q as question-service (:8083)
    participant V as validation-service (:8082)

    C->>KC: POST /token (usuario + contraseña)
    KC-->>C: Access Token JWT (rol: DOCENTE)
    C->>GW: POST /api/preguntas (Authorization: Bearer JWT)
    GW->>GW: Valida firma JWT (JWK Set) y rol DOCENTE/ADMIN
    GW->>GW: Genera X-Correlation-Id y depura X-Auth-*
    GW->>GW: Verifica Rate Limit (Token Bucket)
    GW->>Q: POST /api/preguntas + X-Correlation-Id + X-Auth-User
    Q->>V: POST /api/validaciones/preguntas
    alt Validation responde 200 OK
        V-->>Q: {valida: true}
        Q-->>GW: 201 Created + Pregunta
        GW-->>C: 201 Created + X-Correlation-Id + X-RateLimit-Remaining
    else Microservicio caído o timeout > 8s
        GW->>GW: CircuitBreaker activa Fallback
        GW-->>C: 503 Service Unavailable (JSON controlado)
    end
```

---

## 4. Matriz de Rutas y Autorización RBAC (Keycloak)

| Ruta en Gateway | Microservicio destino | Método(s) | Roles Keycloak permitidos (`app.security.enabled=true`) | Filtros aplicados |
|---|---|---|---|---|
| `/api/preguntas/**` | `question-service` (`:8083`) | `GET` | `DOCENTE`, `REVISOR`, `ADMIN` | CorrelationId, SecurityHeaders, AuthPropagation, RateLimit, CircuitBreaker (`questionCB`) |
| `/api/preguntas/**` | `question-service` (`:8083`) | `POST` | `DOCENTE`, `ADMIN` | CorrelationId, SecurityHeaders, AuthPropagation, RateLimit, CircuitBreaker (`questionCB`) |
| `/api/validaciones/**` | `validation-service` (`:8082`) | `POST` | `DOCENTE`, `ADMIN` | CorrelationId, SecurityHeaders, AuthPropagation, RateLimit, CircuitBreaker (`validationCB`) |
| `/api/revisiones/**` | `lifecycle-service` (`:8084`) | `GET` | `DOCENTE`, `REVISOR`, `ADMIN` | CorrelationId, SecurityHeaders, AuthPropagation, RateLimit, CircuitBreaker (`lifecycleCB`) |
| `/actuator/health`, `/actuator/info` | `api-gateway` | `GET` | Público (`permitAll`) | Healthcheck Docker |
| `/fallback/**` | `api-gateway` (`FallbackController`) | `*` | Interno / Público | Respuesta JSON `503` |

---

## 5. Estrategia de Despliegue por Escala (Deployability)

1. **Escala Pequeña (`< 50` usuarios concurrentes):**
   - Despliegue mediante `docker-compose.yml` en un único host.
   - `1` instancia de `api-gateway` (`:8080`), Rate Limiter en memoria (sin Redis adicional), `1` instancia por microservicio.
2. **Escala Mediana (`50 – 10.000` usuarios concurrentes):**
   - `2–4` réplicas de `api-gateway` detrás de un balanceador NGINX/HAProxy.
   - Puertos `8082`, `8083` y `8084` cerrados al exterior; acceso exclusivo vía `:8080`.
   - Rate Limiting distribuido en Redis y perfil `keycloak` activado (`SPRING_PROFILES_ACTIVE=keycloak`).
3. **Escala Grande (`> 10.000` usuarios concurrentes / cientos de miles de usuarios):**
   - Orquestación en Kubernetes con **Horizontal Pod Autoscaler (HPA)** sobre `api-gateway` (escalado reactivo según CPU/RPS).
   - Terminación TLS en Ingress Controller, clúster Redis para límites globales, Keycloak en alta disponibilidad y bases de datos/broker replicados.
