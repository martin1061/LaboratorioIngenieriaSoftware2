const defaults = {
  API_URL: 'http://localhost:8080',
  KEYCLOAK_URL: 'http://localhost:8180',
  KEYCLOAK_REALM: 'saberpro',
  KEYCLOAK_CLIENT_ID: 'saberpro-api',
};

export const config = { ...defaults, ...(window.__CONFIG__ || {}) };
