import Keycloak from "keycloak-js";

export const keycloak = new Keycloak({
  url: import.meta.env.VITE_KEYCLOAK_URL ?? "http://localhost:8180",
  realm: import.meta.env.VITE_KEYCLOAK_REALM ?? "kanban",
  clientId: import.meta.env.VITE_KEYCLOAK_CLIENT_ID ?? "kanban-frontend",
});

let authInitialization: Promise<boolean> | undefined;

export async function initializeAuth(): Promise<boolean> {
  if (keycloak.didInitialize) {
    return keycloak.authenticated;
  }

  authInitialization ??= keycloak.init({
    onLoad: "check-sso",
    pkceMethod: "S256",
    checkLoginIframe: false,
  });

  return authInitialization;
}

export async function getAccessToken(): Promise<string | undefined> {
  if (!keycloak.authenticated) return undefined;
  await keycloak.updateToken(30).catch(() => false);
  return keycloak.token;
}

export async function login(): Promise<void> {
  await keycloak.login({
    redirectUri: window.location.origin,
  });
}

export async function logout(): Promise<void> {
  await keycloak.logout({
    redirectUri: `${window.location.origin}/login`,
  });
}
