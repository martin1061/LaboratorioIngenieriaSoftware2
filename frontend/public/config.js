// Configuración en tiempo de ejecución. En Docker este archivo se regenera
// al arrancar el contenedor a partir de variables de entorno (ver docker-entrypoint.sh).
window.__CONFIG__ = {
  API_URL: 'http://localhost:8080',
  KEYCLOAK_URL: 'http://localhost:8180',
  KEYCLOAK_REALM: 'saberpro',
  KEYCLOAK_CLIENT_ID: 'saberpro-api',
};
