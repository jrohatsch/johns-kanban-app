import Keycloak from "keycloak-js";
import { base } from "$lib/paths";
import { DEMO_MODE } from "$lib/demo";

/**
 * Keycloak lives on this app's own origin: the frontend's nginx proxies
 * `/auth/` to the `keycloak` container (Docker DNS name), so the browser
 * URL works unchanged on localhost, a LAN IP, or any hostname — no public
 * Keycloak URL needs to be configured. VITE_KEYCLOAK_URL only overrides
 * this for setups without the proxy (e.g. a separate Keycloak host).
 */
function resolveKeycloakUrl(): string {
  const configured = import.meta.env.VITE_KEYCLOAK_URL;
  if (configured) return configured;
  if (typeof window === "undefined") return "http://localhost:8180/auth";
  // Plain `npm run dev` (Vite) has no nginx proxy in front of it.
  if (window.location.port === "5173") return "http://localhost:8180";
  return `${window.location.origin}/auth`;
}

/** Demo mode (GitHub Pages): no Keycloak — pretend to be signed in. */
const demoKeycloak = {
  authenticated: true,
  didInitialize: true,
  token: undefined,
  init: async () => true,
  updateToken: async () => true,
  login: async () => {},
  logout: async () => {},
} as unknown as Keycloak;

export const keycloak: Keycloak = DEMO_MODE
  ? demoKeycloak
  : new Keycloak({
      url: resolveKeycloakUrl(),
      realm: import.meta.env.VITE_KEYCLOAK_REALM ?? "kanban",
      clientId: import.meta.env.VITE_KEYCLOAK_CLIENT_ID ?? "kanban-frontend",
    });

let authInitialization: Promise<boolean> | undefined;

export async function initializeAuth(): Promise<boolean> {
  if (DEMO_MODE) return true;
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
  if (DEMO_MODE) return undefined;
  if (!keycloak.authenticated) return undefined;
  await keycloak.updateToken(30).catch(() => false);
  return keycloak.token;
}

export async function login(): Promise<void> {
  if (DEMO_MODE) return;
  await keycloak.login({
    redirectUri: `${window.location.origin}${base}`,
  });
}

export async function logout(): Promise<void> {
  if (DEMO_MODE) return;
  await keycloak.logout({
    redirectUri: `${window.location.origin}${base}/login`,
  });
}
