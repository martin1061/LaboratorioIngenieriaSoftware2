import Keycloak from 'keycloak-js';
import { config } from './config';

export const keycloak = new Keycloak({
  url: config.KEYCLOAK_URL,
  realm: config.KEYCLOAK_REALM,
  clientId: config.KEYCLOAK_CLIENT_ID,
});

let initPromise = null;

/** Inicializa Keycloak una sola vez (Authorization Code + PKCE S256). */
export function initAuth() {
  if (!initPromise) {
    initPromise = keycloak.init({
      onLoad: 'check-sso',
      pkceMethod: 'S256',
      checkLoginIframe: false,
    });
  }
  return initPromise;
}

export const login = () => keycloak.login({ redirectUri: window.location.origin + '/' });
export const logout = () => keycloak.logout({ redirectUri: window.location.origin + '/' });

/** Devuelve un access token vigente, renovándolo si le quedan menos de 30 s. */
export async function getToken() {
  if (!keycloak.authenticated) return null;
  try {
    await keycloak.updateToken(30);
  } catch {
    await keycloak.login();
  }
  return keycloak.token;
}
