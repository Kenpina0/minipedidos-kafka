package com.minipedidos.rabbitadmin.service;

import com.minipedidos.rabbitadmin.dto.BindingRequest;
import com.minipedidos.rabbitadmin.dto.ExchangeRequest;
import com.minipedidos.rabbitadmin.dto.QueueRequest;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.core.*;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;

import java.util.List;
import java.util.Map;

/**
 * Administración de RabbitMQ.
 * - Declaración/eliminación de colas, exchanges y bindings con AmqpAdmin.
 * - Consulta de colas, exchanges, bindings y overview con la API HTTP de
 *   administración (puerto 15672), útil para monitorear el clúster.
 */
@Service
public class RabbitAdminService {

    private static final Logger log = LoggerFactory.getLogger(RabbitAdminService.class);

    private final AmqpAdmin amqpAdmin;
    private final RestClient management;

    public RabbitAdminService(AmqpAdmin amqpAdmin, RestClient management) {
        this.amqpAdmin = amqpAdmin;
        this.management = management;
    }

    // ================= COLAS =================

    public void crearCola(QueueRequest request) {
        QueueBuilder builder = request.durable()
                ? QueueBuilder.durable(request.name())
                : QueueBuilder.nonDurable(request.name());
        if (request.arguments() != null && !request.arguments().isEmpty()) {
            builder.withArguments(request.arguments());
        }
        amqpAdmin.declareQueue(builder.build());
        log.info("Cola declarada: {} (durable={})", request.name(), request.durable());
    }

    public void eliminarCola(String name) {
        amqpAdmin.deleteQueue(name);
        log.info("Cola eliminada: {}", name);
    }

    public List<Map<String, Object>> listarColas() {
        return management.get().uri("/api/queues")
                .retrieve()
                .body(new ParameterizedTypeReference<>() {
                });
    }

    public Map<String, Object> detalleCola(String name) {
        return management.get().uri("/api/queues/%2F/{name}", name)
                .retrieve()
                .body(new ParameterizedTypeReference<>() {
                });
    }

    // ================= EXCHANGES =================

    public void crearExchange(ExchangeRequest request) {
        Exchange exchange = switch (request.type()) {
            case "topic" -> new TopicExchange(request.name(), request.durable(), false);
            case "fanout" -> new FanoutExchange(request.name(), request.durable(), false);
            case "headers" -> new HeadersExchange(request.name(), request.durable(), false);
            default -> new DirectExchange(request.name(), request.durable(), false);
        };
        amqpAdmin.declareExchange(exchange);
        log.info("Exchange declarado: {} tipo={}", request.name(), request.type());
    }

    public void eliminarExchange(String name) {
        amqpAdmin.deleteExchange(name);
        log.info("Exchange eliminado: {}", name);
    }

    public List<Map<String, Object>> listarExchanges() {
        return management.get().uri("/api/exchanges")
                .retrieve()
                .body(new ParameterizedTypeReference<>() {
                });
    }

    // ================= BINDINGS =================

    public void crearBinding(BindingRequest request) {
        Binding.DestinationType type = Binding.DestinationType.valueOf(request.destinationType());
        Binding binding = new Binding(request.destination(), type, request.exchange(),
                request.routingKey(), null);
        amqpAdmin.declareBinding(binding);
        log.info("Binding creado: {} -> {} ({})",
                request.exchange(), request.destination(), request.routingKey());
    }

    public void eliminarBinding(BindingRequest request) {
        Binding.DestinationType type = Binding.DestinationType.valueOf(request.destinationType());
        Binding binding = new Binding(request.destination(), type, request.exchange(),
                request.routingKey(), null);
        amqpAdmin.removeBinding(binding);
        log.info("Binding eliminado: {} -> {}", request.exchange(), request.destination());
    }

    public List<Map<String, Object>> listarBindings() {
        return management.get().uri("/api/bindings")
                .retrieve()
                .body(new ParameterizedTypeReference<>() {
                });
    }

    // ================= OVERVIEW =================

    public Map<String, Object> overview() {
        return management.get().uri("/api/overview")
                .retrieve()
                .body(new ParameterizedTypeReference<>() {
                });
    }
}
