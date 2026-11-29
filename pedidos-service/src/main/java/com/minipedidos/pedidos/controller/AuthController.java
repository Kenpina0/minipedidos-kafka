package com.minipedidos.pedidos.controller;

import com.minipedidos.pedidos.service.JwtService;
import jakarta.validation.constraints.NotBlank;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

/**
 * Emulación del endpoint de token del IDaaS para la demo.
 * En producción el frontend obtiene el JWT directamente del proveedor
 * OIDC (authorization code + PKCE) y este controlador no se usa.
 */
@RestController
@RequestMapping("/api/auth")
public class AuthController {

    private final JwtService jwtService;

    public AuthController(JwtService jwtService) {
        this.jwtService = jwtService;
    }

    public record LoginRequest(
            @NotBlank String username,
            @NotBlank String password) {
    }

    @PostMapping("/token")
    public ResponseEntity<Map<String, Object>> token(@RequestBody LoginRequest request) {
        // Demo: cualquier usuario con contraseña no vacía obtiene un token.
        List<String> roles = List.of("ROLE_USER", "ROLE_ADMIN");
        String token = jwtService.generarToken(request.username(), roles);
        return ResponseEntity.ok(Map.of(
                "access_token", token,
                "token_type", "Bearer",
                "expires_in", 3600,
                "roles", roles));
    }
}
