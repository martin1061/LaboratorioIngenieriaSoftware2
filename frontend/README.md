# Frontend — Banco de Preguntas Saber PRO

SPA en **React 18 + Vite** que consume exclusivamente el **API Gateway** (`:8080`) y autentica con **Keycloak** (Authorization Code + PKCE S256, cliente público `saberpro-api`).

## Funcionalidades
| Pantalla | Rol requerido | Endpoint (vía Gateway) |
|---|---|---|
| Inicio / permisos / estado | cualquiera autenticado | `GET /api/auth/me`, `GET /actuator/health` |
| Listar y ver preguntas | DOCENTE, REVISOR, ADMIN | `GET /api/preguntas`, `GET /api/preguntas/{id}` |
| Nueva pregunta + Validar contenido | DOCENTE, ADMIN | `POST /api/preguntas`, `POST /api/validaciones/preguntas` |
| Enviar a revisión | DOCENTE, ADMIN | `POST /api/preguntas/{id}/enviar-revision` |
| Revisiones procesadas | DOCENTE, REVISOR, ADMIN | `GET /api/revisiones[/{preguntaId}]` |

La interfaz oculta lo que el rol no puede hacer, pero **la autorización real sigue en el Gateway** (401/403/429/503 se muestran con mensajes claros). El pie de página muestra `X-Correlation-Id`, latencia y consumo del *rate limit*.

## Ejecutar con Docker Compose (recomendado)
```bash
docker compose up -d --build --wait
# Frontend: http://localhost:3000
```
Usuarios de prueba: `prof.perez / Docente123*` (DOCENTE), `rev.gomez / Revisor123*` (REVISOR), `admin.saberpro / Admin123*` (ADMIN).

## Desarrollo local
```bash
docker compose up -d --build --wait   # backend + Keycloak
cd frontend && npm install && npm run dev   # http://localhost:3000
```
`public/config.js` define las URLs (`API_URL`, `KEYCLOAK_URL`, realm y client). En Docker se regenera desde variables de entorno.

> El puerto **3000** ya está permitido en `CORS_ALLOWED_ORIGINS` y en los `redirectUris`/`webOrigins` del realm (`keycloak/realm-saberpro.json`), por lo que no requiere cambios en el backend.
