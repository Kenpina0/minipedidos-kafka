package com.minipedidos.pedidos.service;

import io.jsonwebtoken.Claims;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtValidators;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.stereotype.Service;

import javax.crypto.SecretKey;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Base64;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Servicio de JWT.
 *
 * - Modo IDaaS real: si {@code app.jwt.jwk-set-uri} esta configurado, valida
 *   tokens RS256 emitidos por Keycloak contra el JWKS publicado por el
 *   proveedor (y opcionalmente valida el issuer).
 * - Modo demo/fallback: mantiene la emision y validacion HS256 usada por el
 *   endpoint {@code /api/auth/token} para que la demo funcione sin IDaaS.
 */
@Service
public class JwtService {

    private static final Logger log = LoggerFactory.getLogger(JwtService.class);

    private final SecretKey key;
    private final long expirationSeconds;
    private final NimbusJwtDecoder rsDecoder;

    @Autowired
    public JwtService(
            @Value("${app.jwt.secret}") String secret,
            @Value("${app.jwt.expiration-seconds}") long expirationSeconds,
            @Value("${app.jwt.jwk-set-uri:}") String jwkSetUri,
            @Value("${app.jwt.issuer:}") String issuer) {
        this.key = Keys.hmacShaKeyFor(secret.getBytes(StandardCharsets.UTF_8));
        this.expirationSeconds = expirationSeconds;

        if (jwkSetUri != null && !jwkSetUri.isBlank()) {
            NimbusJwtDecoder decoder = NimbusJwtDecoder.withJwkSetUri(jwkSetUri.trim()).build();
            if (issuer != null && !issuer.isBlank()) {
                decoder.setJwtValidator(JwtValidators.createDefaultWithIssuer(issuer.trim()));
            }
            this.rsDecoder = decoder;
            log.info("Validacion JWT RS256 habilitada contra JWKS={} issuer={}", jwkSetUri, issuer);
        } else {
            this.rsDecoder = null;
            log.info("IDaaS no configurado: se usara validacion HS256 de demo");
        }
    }

    /** Constructor de conveniencia para pruebas unitarias en modo HS256. */
    public JwtService(String secret, long expirationSeconds) {
        this(secret, expirationSeconds, "", "");
    }

    public String generarToken(String subject, List<String> roles) {
        Instant now = Instant.now();
        return Jwts.builder()
                .subject(subject)
                .claim("roles", roles)
                .claim("iss", "minipedidos-idaas")
                .issuedAt(Date.from(now))
                .expiration(Date.from(now.plusSeconds(expirationSeconds)))
                .signWith(key)
                .compact();
    }

    public Claims validar(String token) {
        if (rsDecoder != null && esRs256(token)) {
            Jwt jwt = rsDecoder.decode(token);
            Map<String, Object> claims = new HashMap<>(jwt.getClaims());
            // Nimbus entrega exp/iat/nbf como java.time.Instant; jjwt exige Date/Number.
            claims.replaceAll((k, v) -> v instanceof Instant i ? Date.from(i) : v);
            return Jwts.claims().add(claims).build();
        }
        return Jwts.parser()
                .verifyWith(key)
                .build()
                .parseSignedClaims(token)
                .getPayload();
    }

    /** Roles tanto del claim plano "roles" como de realm_access.roles (Keycloak). */
    @SuppressWarnings("unchecked")
    public List<String> roles(Claims claims) {
        Object directos = claims.get("roles");
        if (directos instanceof List<?> lista && !lista.isEmpty()) {
            return lista.stream().map(String::valueOf).toList();
        }
        Object realmAccess = claims.get("realm_access");
        if (realmAccess instanceof Map<?, ?> mapa) {
            Object roles = mapa.get("roles");
            if (roles instanceof List<?> lista) {
                return lista.stream().map(String::valueOf).toList();
            }
        }
        return List.of();
    }

    /** Nombre de usuario legible: preferred_username (Keycloak) o subject. */
    public String usuario(Claims claims) {
        Object preferred = claims.get("preferred_username");
        return preferred != null ? String.valueOf(preferred) : claims.getSubject();
    }

    public Map<String, Object> claimsToMap(Claims claims) {
        Object exp = claims.get("exp");
        String expStr = exp instanceof Date d ? d.toInstant().toString() : String.valueOf(exp);
        return Map.of(
                "sub", String.valueOf(claims.getSubject()),
                "roles", roles(claims),
                "exp", expStr);
    }

    private boolean esRs256(String token) {
        try {
            String header = token.split("\\.")[0];
            String json = new String(Base64.getUrlDecoder().decode(header), StandardCharsets.UTF_8);
            return json.contains("RS256");
        } catch (Exception ex) {
            return false;
        }
    }
}
