package com.minipedidos.pedidos.service;

import io.jsonwebtoken.Claims;
import io.jsonwebtoken.JwtException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Pruebas del servicio que emite y valida los JWT (simula el IDaaS).
 */
class JwtServiceTest {

    private static final String SECRET = "clave-de-prueba-suficientemente-larga-para-hmac-sha256-1234567890";

    private final JwtService jwtService = new JwtService(SECRET, 3600);

    @Test
    @DisplayName("el token generado es valido y conserva subject y roles")
    void tokenValido() {
        String token = jwtService.generarToken("estudiante", List.of("USER", "ADMIN"));

        assertThat(token).isNotBlank();
        assertThat(token.split("\\.")).hasSize(3);

        Claims claims = jwtService.validar(token);
        assertThat(claims.getSubject()).isEqualTo("estudiante");
        assertThat(claims.get("roles", List.class)).containsExactly("USER", "ADMIN");
        assertThat(claims.getIssuer()).isEqualTo("minipedidos-idaas");
    }

    @Test
    @DisplayName("un token manipulado es rechazado")
    void tokenInvalido() {
        String token = jwtService.generarToken("estudiante", List.of("USER"));
        String manipulado = token.substring(0, token.length() - 4) + "AAAA";

        assertThatThrownBy(() -> jwtService.validar(manipulado))
                .isInstanceOf(JwtException.class);
    }

    @Test
    @DisplayName("un token firmado con otro secreto es rechazado")
    void tokenDeOtroEmisor() {
        JwtService otro = new JwtService("otro-secreto-distinto-para-la-prueba-1234567890abcdefgh", 3600);
        String ajeno = otro.generarToken("intruso", List.of("USER"));

        assertThatThrownBy(() -> jwtService.validar(ajeno))
                .isInstanceOf(JwtException.class);
    }
}
