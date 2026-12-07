#!/bin/sh
# Genera /config.js con la configuración de runtime a partir de variables de entorno.
cat > /usr/share/nginx/html/config.js <<JS
window.__CONFIG__ = {
  API_URL: "${API_URL:-http://localhost:8080}",
  KEYCLOAK_URL: "${KEYCLOAK_URL:-http://localhost:8180}",
  KEYCLOAK_REALM: "${KEYCLOAK_REALM:-saberpro}",
  KEYCLOAK_CLIENT_ID: "${KEYCLOAK_CLIENT_ID:-saberpro-api}"
};
JS
exec nginx -g 'daemon off;'
