package com.minipedidos.rabbitadmin.controller;

import com.minipedidos.rabbitadmin.dto.BindingRequest;
import com.minipedidos.rabbitadmin.dto.ExchangeRequest;
import com.minipedidos.rabbitadmin.dto.QueueRequest;
import com.minipedidos.rabbitadmin.service.RabbitAdminService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/rabbit")
public class RabbitAdminController {

    private final RabbitAdminService service;

    public RabbitAdminController(RabbitAdminService service) {
        this.service = service;
    }

    @GetMapping("/health")
    public Map<String, Object> health() {
        return Map.of("servicio", "rabbit-admin-service", "estado", "UP");
    }

    // ---------------- COLAS ----------------

    @GetMapping("/queues")
    public List<Map<String, Object>> colas() {
        return service.listarColas();
    }

    @GetMapping("/queues/{name}")
    public Map<String, Object> cola(@PathVariable String name) {
        return service.detalleCola(name);
    }

    @PostMapping("/queues")
    public ResponseEntity<Map<String, Object>> crearCola(@Valid @RequestBody QueueRequest request) {
        service.crearCola(request);
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(Map.of("mensaje", "Cola creada", "cola", request.name()));
    }

    @DeleteMapping("/queues/{name}")
    public Map<String, Object> eliminarCola(@PathVariable String name) {
        service.eliminarCola(name);
        return Map.of("mensaje", "Cola eliminada", "cola", name);
    }

    // ---------------- EXCHANGES ----------------

    @GetMapping("/exchanges")
    public List<Map<String, Object>> exchanges() {
        return service.listarExchanges();
    }

    @PostMapping("/exchanges")
    public ResponseEntity<Map<String, Object>> crearExchange(
            @Valid @RequestBody ExchangeRequest request) {
        service.crearExchange(request);
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(Map.of("mensaje", "Exchange creado", "exchange", request.name(),
                        "tipo", request.type()));
    }

    @DeleteMapping("/exchanges/{name}")
    public Map<String, Object> eliminarExchange(@PathVariable String name) {
        service.eliminarExchange(name);
        return Map.of("mensaje", "Exchange eliminado", "exchange", name);
    }

    // ---------------- BINDINGS ----------------

    @GetMapping("/bindings")
    public List<Map<String, Object>> bindings() {
        return service.listarBindings();
    }

    @PostMapping("/bindings")
    public ResponseEntity<Map<String, Object>> crearBinding(
            @Valid @RequestBody BindingRequest request) {
        service.crearBinding(request);
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(Map.of("mensaje", "Binding creado",
                        "exchange", request.exchange(),
                        "destino", request.destination(),
                        "routingKey", request.routingKey()));
    }

    @DeleteMapping("/bindings")
    public Map<String, Object> eliminarBinding(@Valid @RequestBody BindingRequest request) {
        service.eliminarBinding(request);
        return Map.of("mensaje", "Binding eliminado",
                "exchange", request.exchange(), "destino", request.destination());
    }

    // ---------------- OVERVIEW ----------------

    @GetMapping("/overview")
    public Map<String, Object> overview() {
        return service.overview();
    }
}
