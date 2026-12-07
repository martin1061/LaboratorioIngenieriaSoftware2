# Integración de Keycloak (OAuth2 / OIDC) — Banco de Preguntas Saber PRO

Este documento describe la integración de **Keycloak** como Proveedor de Identidad (IdP) para la autenticación y autorización centralizada del proyecto **Banco de Preguntas Saber PRO** (`api-gateway` + microservicios `question-service`, `validation-service` y `lifecycle-service`).

---

## 1. Arquitectura de Seguridad

- **Patrón:** *OAuth2 Resource Server Stateless* en el borde (`api-gateway`, Spring Cloud Gateway / WebFlux) con validación local de tokens JWT **RS256** contra el endpoint JWKS de Keycloak.
- **Validaciones criptográficas y de claims:**
  - Firma **RS256** (JWKS en `KEYCLOAK_JWK_SET_URI`) y vigencia (`exp`/`nbf`).
  - Emisor (`iss` = `KEYCLOAK_ISSUER_URI`).
  - Audiencia / cliente destino (`aud` o `azp` = `KEYCLOAK_AUDIENCE`) mediante `KeycloakAudienceValidator`.
- **Control de acceso basado en roles (RBAC):**
  - `KeycloakRealmRoleConverter` traduce `realm_access.roles` y `resource_access.<clientId>.roles` a autoridades `ROLE_*`.
  - Matriz de autorización en `GatewaySecurityConfig`:

| Ruta | Método | Roles permitidos | Respuesta sin token / sin rol |
|---|---|---|---|
| `/actuator/health`, `/actuator/info`, `/fallback/**` | `GET` | Público | `200 OK` |
| `/api/auth/me` | `GET` | Cualquier usuario autenticado | `401` |
| `/api/preguntas/**` | `GET` | `DOCENTE`, `REVISOR`, `ADMIN` | `401` / `403` |
| `/api/preguntas/**` | `POST` | `DOCENTE`, `ADMIN` | `401` / `403` |
| `/api/revisiones/**` | `GET` | `DOCENTE`, `REVISOR`, `ADMIN` | `401` / `403` |
| `/api/validaciones/**` | `POST` | `DOCENTE`, `ADMIN` | `401` / `403` |
| `/actuator/**` (resto) | Todos | `ADMIN` | `401` / `403` |

- **Anti-suplantación y propagación de identidad:** `AuthHeaderPropagationFilter` elimina cabeceras `X-Auth-*` enviadas por clientes externos y propaga únicamente la identidad verificada (`X-Auth-Subject`, `X-Auth-User`, `X-Auth-Roles`) hacia los microservicios internos.
- **Gestión de sesiones y tokens:** Backend 100% *stateless*. Access Token de vida corta (`300s`), Refresh Token con expiración de inactividad (`1800s`), vida máxima (`28800s`) y rotación obligatoria (`revokeRefreshToken: true`, `refreshTokenMaxReuse: 0`).

---

## 2. Resumen de Cambios Realizados

### Archivos creados
- `keycloak/realm-saberpro.json`: definición declarativa del realm `saberpro`, roles (`DOCENTE`, `REVISOR`, `ADMIN`), clientes (`saberpro-api` y `saberpro-service`), *audience mapper* y usuarios de prueba.
- `.env.example`: plantilla de variables de entorno para Keycloak, seguridad del Gateway, CORS y Rate Limiting.
- `api-gateway/src/main/java/co/edu/unicauca/saberpro/gateway/security/KeycloakAudienceValidator.java`: validador `OAuth2TokenValidator<Jwt>` para `aud`/`azp`.
- `api-gateway/src/main/java/co/edu/unicauca/saberpro/gateway/api/AuthController.java`: endpoint `GET /api/auth/me` para introspección de identidad y roles.
- `api-gateway/src/test/java/co/edu/unicauca/saberpro/gateway/security/KeycloakAudienceValidatorTest.java`: pruebas unitarias del validador de audiencia.
- `KEYCLOAK_INTEGRATION.md`: esta guía de arquitectura, configuración y pruebas.

### Archivos modificados
- `docker-compose.yml`: incorporado servicio `keycloak` (`quay.io/keycloak/keycloak:26.1`) con `--import-realm` y *healthcheck*; activada seguridad por defecto (`APP_SECURITY_ENABLED=true`) y variables OIDC en `api-gateway`.
- `api-gateway/src/main/java/co/edu/unicauca/saberpro/gateway/security/GatewaySecurityConfig.java`: encadenamiento de `KeycloakAudienceValidator` en `ReactiveJwtDecoder` y regla explícita para `GET /api/auth/me`.
- `api-gateway/src/main/resources/application.yml` y `application-keycloak.yml`: propiedad `app.security.expected-audience`.
- `api-gateway/src/test/java/co/edu/unicauca/saberpro/gateway/ApiGatewayKeycloakSecurityTest.java`: prueba de `GET /api/auth/me` (`401` sin token y `200` con token válido).
- `scripts/smoke_test_gateway.py`: soporte para autenticación real contra Keycloak (`--keycloak http://localhost:8180`) verificando `401`, `/api/auth/me`, `403` para `REVISOR` y flujo completo con `DOCENTE`.

---

## 3. Cómo Levantar Keycloak y el Proyecto Localmente

### Opción A: Stack completo con Docker Compose (Recomendado)

1. *(Opcional)* Copia las variables de entorno si deseas personalizarlas:
   ```bash
   cp .env.example .env
   ```
2. Levanta todos los servicios (Keycloak, RabbitMQ, microservicios y API Gateway):
   ```bash
   docker compose up -d --build --wait
   ```
3. Verifica que Keycloak y el Gateway estén saludables:
   - Consola Admin de Keycloak: `http://localhost:8180` (`admin` / `admin`)
   - Descubrimiento OIDC del realm: `http://localhost:8180/realms/saberpro/.well-known/openid-configuration`
   - Salud del API Gateway: `http://localhost:8080/actuator/health`

### Opción B: Levantar solo Keycloak en Docker (para ejecutar `api-gateway` desde IDE/Maven)

```bash
docker run -d --name saberpro-keycloak \
  -p 8180:8080 \
  -e KC_BOOTSTRAP_ADMIN_USERNAME=admin \
  -e KC_BOOTSTRAP_ADMIN_PASSWORD=admin \
  -e KC_HOSTNAME=http://localhost:8180 \
  -e KC_HOSTNAME_STRICT=false \
  -e KC_HTTP_ENABLED=true \
  -v "$(pwd)/keycloak/realm-saberpro.json:/opt/keycloak/data/import/realm-saberpro.json:ro" \
  quay.io/keycloak/keycloak:26.1 start-dev --import-realm
```

Y ejecuta el Gateway con el perfil `keycloak`:
```bash
mvn -pl api-gateway spring-boot:run -Dspring-boot.run.profiles=keycloak \
  -Dspring-boot.run.arguments="--spring.security.oauth2.resourceserver.jwt.jwk-set-uri=http://localhost:8180/realms/saberpro/protocol/openid-connect/certs"
```

---

## 4. Configuración del Realm, Clientes y Usuarios

Al iniciar con `--import-realm`, Keycloak carga automáticamente `keycloak/realm-saberpro.json` con:

- **Realm:** `saberpro`
- **Roles de Realm:** `DOCENTE`, `REVISOR`, `ADMIN`
- **Clientes:**
  - `saberpro-api` (público, **Authorization Code + PKCE S256** y Direct Access Grants habilitado para pruebas locales, con *Audience Mapper* `aud: saberpro-api`).
  - `saberpro-service` (confidencial, **Client Credentials Flow**, secreto de desarrollo `saberpro-service-dev-secret`, rol `DOCENTE`).
- **Usuarios de prueba precargados:**

| Usuario | Contraseña | Rol |
|---|---|---|
| `prof.perez` | `Docente123*` | `DOCENTE` |
| `rev.gomez` | `Revisor123*` | `REVISOR` |
| `admin.saberpro` | `Admin123*` | `ADMIN` |

> Si deseas crear la configuración manualmente en la Consola Admin (`http://localhost:8180`), crea el realm `saberpro`, define los 3 roles en **Realm roles**, crea el cliente `saberpro-api` (OpenID Connect, *Standard flow* + PKCE `S256`, *Redirect URIs* `http://localhost:8080/*` y `https://oauth.pstmn.io/v1/callback`), añade un *Audience Mapper* hacia `saberpro-api` en *Client scopes → saberpro-api-dedicated*, y crea los usuarios asignándoles sus roles.

---

## 5. Cómo Probar Login, Rutas Protegidas y Logout

### 5.1. Prueba automatizada E2E (Recomendado)
Con el stack levantado en Docker Compose:
```bash
python scripts/smoke_test_gateway.py --keycloak http://localhost:8180
```
Esto valida automáticamente:
1. `/actuator/health` → `200 OK`
2. `GET /api/preguntas` sin token → `401 Unauthorized`
3. Login de `prof.perez` (`DOCENTE`) y `GET /api/auth/me` → `200 OK`
4. Login de `rev.gomez` (`REVISOR`) y `POST /api/preguntas` → `403 Forbidden`
5. Flujo completo de `DOCENTE`: `GET /api/preguntas` (`200`) → `POST /api/preguntas` (`201`) → `POST /api/preguntas/{id}/enviar-revision` (`202`) → `GET /api/revisiones/{id}` (`200`).

### 5.2. Prueba manual con `curl` (Login, Rutas Protegidas y Logout)

1. **Verificar rechazo sin token (`401 Unauthorized`):**
   ```bash
   curl -i http://localhost:8080/api/preguntas
   ```

2. **Login (obtener Access Token y Refresh Token como `DOCENTE`):**
   ```bash
   TOKEN_JSON=$(curl -s -X POST "http://localhost:8180/realms/saberpro/protocol/openid-connect/token" \
     -H "Content-Type: application/x-www-form-urlencoded" \
     -d "grant_type=password" \
     -d "client_id=saberpro-api" \
     -d "username=prof.perez" \
     -d "password=Docente123*")
   ACCESS_TOKEN=$(echo "$TOKEN_JSON" | jq -r .access_token)
   REFRESH_TOKEN=$(echo "$TOKEN_JSON" | jq -r .refresh_token)
   ```

3. **Consultar identidad autenticada (`200 OK`):**
   ```bash
   curl -i http://localhost:8080/api/auth/me \
     -H "Authorization: Bearer $ACCESS_TOKEN"
   ```

4. **Consultar ruta protegida (`200 OK`):**
   ```bash
   curl -i http://localhost:8080/api/preguntas \
     -H "Authorization: Bearer $ACCESS_TOKEN"
   ```

5. **Verificar autorización por rol (`403 Forbidden` con `REVISOR`):**
   Repite el paso 2 con `username=rev.gomez` / `password=Revisor123*` y ejecuta:
   ```bash
   curl -i -X POST http://localhost:8080/api/preguntas \
     -H "Authorization: Bearer $REVISOR_TOKEN" \
     -H "Content-Type: application/json" \
     --data-binary @ejemplo-pregunta.json
   ```

6. **Login interactivo (Authorization Code + PKCE en Postman):**
   - En la pestaña **Authorization** selecciona **OAuth 2.0** → *Grant Type:* `Authorization Code (With PKCE)`.
   - **Auth URL:** `http://localhost:8180/realms/saberpro/protocol/openid-connect/auth`
   - **Access Token URL:** `http://localhost:8180/realms/saberpro/protocol/openid-connect/token`
   - **Client ID:** `saberpro-api` | **Code Challenge Method:** `SHA-256` | **Scope:** `openid profile email roles`
   - **Callback URL:** `https://oauth.pstmn.io/v1/callback`

7. **Logout (cerrar sesión SSO e invalidar Refresh Token):**
   ```bash
   curl -i -X POST "http://localhost:8180/realms/saberpro/protocol/openid-connect/logout" \
     -H "Content-Type: application/x-www-form-urlencoded" \
     -d "client_id=saberpro-api" \
     -d "refresh_token=$REFRESH_TOKEN"
   ```
   Keycloak responderá `204 No Content`, cerrando la sesión activa y revocando el `refresh_token`.

---

## 6. Recomendaciones para Producción

- Deshabilitar `directAccessGrantsEnabled` en el cliente `saberpro-api`.
- Configurar `sslRequired: "all"` y servir Keycloak y el Gateway exclusivamente sobre HTTPS/TLS.
- Restringir `CORS_ALLOWED_ORIGINS` a los orígenes exactos autorizados.
- Retirar la publicación de puertos internos `8082–8084` en `docker-compose.yml` para forzar que todo el tráfico pase por `api-gateway` (`:8080`).
- Sustituir secretos de desarrollo (`KEYCLOAK_ADMIN_PASSWORD`, `saberpro-service-dev-secret`) por valores gestionados en un gestor de secretos.
