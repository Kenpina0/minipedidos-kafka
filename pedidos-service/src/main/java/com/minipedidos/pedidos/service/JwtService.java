package com.minipedidos.pedidos.service;

import io.jsonwebtoken.Claims;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import javax.crypto.SecretKey;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Date;
import java.util.List;
import java.util.Map;

/**
 * Servicio de JWT. En el entorno real el token es emitido por el IDaaS
 * (Keycloak / Auth0 / Entra ID) y este servicio solo valida la firma.
 * Para la demo se incluye la emisión de un token firmado con el mismo
 * secreto, de modo que el flujo OAuth2/OIDC pueda reproducirse sin depender
 * de un proveedor externo.
 */
@Service
public class JwtService {

    private final SecretKey key;
    private final long expirationSeconds;

    public JwtService(
            @Value("${app.jwt.secret}") String secret,
            @Value("${app.jwt.expiration-seconds}") long expirationSeconds) {
        this.key = Keys.hmacShaKeyFor(secret.getBytes(StandardCharsets.UTF_8));
        this.expirationSeconds = expirationSeconds;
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
        return Jwts.parser()
                .verifyWith(key)
                .build()
                .parseSignedClaims(token)
                .getPayload();
    }

    public Map<String, Object> claimsToMap(Claims claims) {
        return Map.of(
                "sub", claims.getSubject(),
                "roles", claims.get("roles", List.class),
                "exp", claims.getExpiration().toInstant().toString());
    }
}
