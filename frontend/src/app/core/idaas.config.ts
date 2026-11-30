/**
 * Configuracion del IDaaS (Keycloak) usada por el frontend.
 *
 * El token se solicita directamente al endpoint OIDC de Keycloak con el flujo
 * Resource Owner Password Credentials (direct access grants), habilitado en el
 * realm de demo. En un entorno productivo se recomienda Authorization Code +
 * PKCE con keycloak-js; el backend valida el mismo JWT RS256 en ambos casos.
 */
export const IDAAS = {
  enabled: true,
  tokenUrl: 'http://localhost:8088/realms/minipedidos/protocol/openid-connect/token',
  clientId: 'minipedidos-frontend',
  // Endpoint de emision HS256 de respaldo cuando Keycloak no esta disponible.
  demoTokenUrl: '/api/auth/token'
};
