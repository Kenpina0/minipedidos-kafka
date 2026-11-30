package com.minipedidos.pedidos.service;

import com.minipedidos.common.dto.PedidoRequest;
import com.minipedidos.common.dto.PedidoResponse;
import com.minipedidos.common.event.PedidoCreadoEvent;
import com.minipedidos.pedidos.entity.PedidoEntity;
import com.minipedidos.pedidos.producer.KafkaEventProducer;
import com.minipedidos.pedidos.producer.RabbitPedidoProducer;
import com.minipedidos.pedidos.repository.PedidoRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Logica de negocio de pedidos.
 *
 * El pedido se persiste en la base de datos cloud mediante
 * {@link PedidoRepository} (JPA/Hibernate) y luego se publica el mismo evento
 * de dominio por los dos canales de mensajeria: RabbitMQ (procesamiento de
 * pedidos) y Kafka (streaming/analitica).
 */
@Service
public class PedidoService {

    private static final Logger log = LoggerFactory.getLogger(PedidoService.class);

    private final PedidoRepository pedidoRepository;
    private final KafkaEventProducer kafkaProducer;
    private final RabbitPedidoProducer rabbitProducer;

    public PedidoService(PedidoRepository pedidoRepository,
                         KafkaEventProducer kafkaProducer,
                         RabbitPedidoProducer rabbitProducer) {
        this.pedidoRepository = pedidoRepository;
        this.kafkaProducer = kafkaProducer;
        this.rabbitProducer = rabbitProducer;
    }

    @Transactional
    public PedidoResponse crearPedido(PedidoRequest request) {
        String correlationId = UUID.randomUUID().toString();
        Instant ahora = Instant.now();

        PedidoEntity entity = new PedidoEntity(
                request.getCliente().trim(),
                request.getProducto().trim(),
                request.getCantidad(),
                "PENDIENTE",
                ahora,
                correlationId);

        // 1) Persistencia real en la base de datos cloud (ID generado por la BD)
        PedidoEntity guardado = pedidoRepository.save(entity);
        Long id = guardado.getPedidoId();

        PedidoCreadoEvent evento = new PedidoCreadoEvent(
                id,
                guardado.getCliente(),
                guardado.getProducto(),
                guardado.getCantidad(),
                guardado.getEstado(),
                guardado.getTimestamp(),
                guardado.getCorrelationId(),
                PedidoCreadoEvent.CURRENT_VERSION);

        PedidoResponse respuesta = toResponse(guardado);

        // 2) RabbitMQ: procesamiento de pedidos (cola + DLQ)
        rabbitProducer.enviarPedido(evento);

        // 3) Kafka: evento de dominio para streaming y consumidores analiticos
        kafkaProducer.publicarPedidoCreado(evento);

        log.info("Pedido {} persistido en BD y publicado en RabbitMQ y Kafka (correlationId={})",
                id, correlationId);
        return respuesta;
    }

    @Transactional(readOnly = true)
    public List<PedidoResponse> listar() {
        return pedidoRepository.findAllByOrderByPedidoIdAsc().stream()
                .map(this::toResponse)
                .toList();
    }

    @Transactional(readOnly = true)
    public Optional<PedidoResponse> obtener(Long id) {
        return pedidoRepository.findById(id).map(this::toResponse);
    }

    @Transactional
    public void actualizarEstado(Long id, String nuevoEstado) {
        pedidoRepository.findById(id).ifPresent(entity -> {
            entity.setEstado(nuevoEstado);
            pedidoRepository.save(entity);
            log.info("Pedido {} actualizado a estado {}", id, nuevoEstado);
        });
    }

    private PedidoResponse toResponse(PedidoEntity entity) {
        return new PedidoResponse(
                entity.getPedidoId(),
                entity.getCliente(),
                entity.getProducto(),
                entity.getCantidad(),
                entity.getEstado(),
                entity.getTimestamp(),
                entity.getCorrelationId());
    }
}
