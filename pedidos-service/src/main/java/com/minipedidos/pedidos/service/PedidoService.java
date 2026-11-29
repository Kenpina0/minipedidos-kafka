package com.minipedidos.pedidos.service;

import com.minipedidos.common.dto.PedidoRequest;
import com.minipedidos.common.dto.PedidoResponse;
import com.minipedidos.common.event.PedidoCreadoEvent;
import com.minipedidos.pedidos.producer.KafkaEventProducer;
import com.minipedidos.pedidos.producer.RabbitPedidoProducer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Lógica de negocio de pedidos. Mantiene un almacén en memoria para la demo
 * y orquesta la publicación del mismo evento por los dos canales:
 * RabbitMQ (procesamiento de pedidos) y Kafka (streaming/analítica).
 */
@Service
public class PedidoService {

    private static final Logger log = LoggerFactory.getLogger(PedidoService.class);

    private final KafkaEventProducer kafkaProducer;
    private final RabbitPedidoProducer rabbitProducer;
    private final AtomicLong secuencia = new AtomicLong(1000);
    private final Map<Long, PedidoResponse> pedidos = new ConcurrentHashMap<>();

    public PedidoService(KafkaEventProducer kafkaProducer,
                         RabbitPedidoProducer rabbitProducer) {
        this.kafkaProducer = kafkaProducer;
        this.rabbitProducer = rabbitProducer;
    }

    public PedidoResponse crearPedido(PedidoRequest request) {
        long id = secuencia.incrementAndGet();
        String correlationId = UUID.randomUUID().toString();
        Instant ahora = Instant.now();

        PedidoCreadoEvent evento = new PedidoCreadoEvent(
                id,
                request.getCliente().trim(),
                request.getProducto().trim(),
                request.getCantidad(),
                "PENDIENTE",
                ahora,
                correlationId,
                PedidoCreadoEvent.CURRENT_VERSION);

        PedidoResponse respuesta = new PedidoResponse(
                id, evento.cliente(), evento.producto(), evento.cantidad(),
                evento.estado(), ahora, correlationId);

        pedidos.put(id, respuesta);

        // 1) RabbitMQ: procesamiento de pedidos (cola + DLQ)
        rabbitProducer.enviarPedido(evento);

        // 2) Kafka: evento de dominio para streaming y consumidores analíticos
        kafkaProducer.publicarPedidoCreado(evento);

        log.info("Pedido {} creado y publicado en RabbitMQ y Kafka (correlationId={})",
                id, correlationId);
        return respuesta;
    }

    public List<PedidoResponse> listar() {
        return pedidos.values().stream()
                .sorted(Comparator.comparing(PedidoResponse::pedidoId))
                .toList();
    }

    public Optional<PedidoResponse> obtener(Long id) {
        return Optional.ofNullable(pedidos.get(id));
    }

    public void actualizarEstado(Long id, String nuevoEstado) {
        pedidos.computeIfPresent(id, (k, v) -> new PedidoResponse(
                v.pedidoId(), v.cliente(), v.producto(), v.cantidad(),
                nuevoEstado, v.timestamp(), v.correlationId()));
    }
}
