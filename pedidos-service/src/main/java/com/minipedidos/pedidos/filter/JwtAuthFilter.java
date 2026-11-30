package com.minipedidos.pedidos.filter;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.minipedidos.pedidos.service.JwtService;
import io.jsonwebtoken.Claims;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.Map;

/**
 * Filtro que valida el JWT recibido desde el IDaaS antes de permitir el
 * acceso a los endpoints protegidos del backend.
 *
 * - Sin cabecera Authorization -> 401.
 * - Token inválido, expirado o con firma incorrecta -> 401.
 * - Token válido -> continúa la cadena y expone el usuario en request.
 */
@Component
public class JwtAuthFilter extends OncePerRequestFilter {

    private static final Logger log = LoggerFactory.getLogger(JwtAuthFilter.class);
    private static final ObjectMapper MAPPER = new ObjectMapper();

    private final JwtService jwtService;
    private final boolean enabled;

    public JwtAuthFilter(JwtService jwtService,
                         @Value("${app.jwt.enabled:true}") boolean enabled) {
        this.jwtService = jwtService;
        this.enabled = enabled;
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        String path = request.getRequestURI();
        return !enabled
                || "OPTIONS".equalsIgnoreCase(request.getMethod())
                || path.startsWith("/api/auth")
                || path.startsWith("/api/public")
                || path.contains("/public/")
                || path.startsWith("/actuator")
                || path.startsWith("/swagger")
                || path.startsWith("/v3/api-docs");
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request,
                                    HttpServletResponse response,
                                    FilterChain filterChain)
            throws ServletException, IOException {

        String header = request.getHeader("Authorization");
        if (header == null || !header.startsWith("Bearer ")) {
            rechazar(response, "Falta el token JWT (cabecera Authorization: Bearer ...)");
            return;
        }

        String token = header.substring(7).trim();
        try {
            Claims claims = jwtService.validar(token);
            request.setAttribute("usuario", jwtService.usuario(claims));
            request.setAttribute("roles", jwtService.roles(claims));
            filterChain.doFilter(request, response);
        } catch (Exception ex) {
            log.warn("JWT rechazado: {}", ex.getMessage());
            rechazar(response, "Token JWT inválido o expirado");
        }
    }

    private void rechazar(HttpServletResponse response, String mensaje) throws IOException {
        response.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
        response.setContentType("application/json;charset=UTF-8");
        MAPPER.writeValue(response.getWriter(), Map.of(
                "status", 401,
                "error", "Unauthorized",
                "mensaje", mensaje));
    }
}
