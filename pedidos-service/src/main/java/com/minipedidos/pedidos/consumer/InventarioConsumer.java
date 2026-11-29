package com.minipedidos.pedidos.consumer;

import com.minipedidos.common.KafkaTopics;
import com.minipedidos.common.event.PedidoCreadoEvent;
import com.minipedidos.common.event.PedidoEstadoEvent;
import com.minipedidos.pedidos.producer.KafkaEventProducer;
import com.minipedidos.pedidos.service.PedidoService;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;

import java.time.Instant;

/**
 * Consumidor del grupo "inventario-group".
 * Reserva stock y publica un nuevo evento en "pedidos-estado".
 * Es el ejemplo de reacción en tiempo real: un evento dispara otro proceso.
 */
@Component
public class InventarioConsumer {

    private static final Logger log = LoggerFactory.getLogger(InventarioConsumer.class);

    private final PedidoService pedidoService;
    private final KafkaEventProducer producer;

    public InventarioConsumer(PedidoService pedidoService, KafkaEventProducer producer) {
        this.pedidoService = pedidoService;
        this.producer = producer;
    }

    @KafkaListener(
            topics = KafkaTopics.PEDIDOS_CREADOS,
            groupId = KafkaTopics.GROUP_INVENTARIO,
            containerFactory = "pedidoCreadoKafkaListenerContainerFactory")
    public void reservarInventario(ConsumerRecord<String, PedidoCreadoEvent> record) {
        PedidoCreadoEvent evento = record.value();

        log.info("[inventario-group] partición={} offset={} pedido={} producto={} cantidad={}",
                record.partition(), record.offset(),
                evento.pedidoId(), evento.producto(), evento.cantidad());

        // Validación defensiva: un payload corrupto no debe detener el consumo.
        if (evento.pedidoId() == null || evento.producto() == null) {
            throw new IllegalArgumentException("Evento de pedido incompleto");
        }
        // Caso de prueba: producto "ERROR" fuerza el envío al DLT.
        // Antes de fallar dejamos el pedido marcado como RECHAZADO para que el
        // negocio vea el resultado; el mensaje igualmente viaja al tópico DLT.
        if ("ERROR".equalsIgnoreCase(evento.producto())) {
            pedidoService.actualizarEstado(evento.pedidoId(), "RECHAZADO");
            throw new IllegalArgumentException(
                    "Producto inválido para inventario: " + evento.producto());
        }

        pedidoService.actualizarEstado(evento.pedidoId(), "RESERVADO");

        PedidoEstadoEvent estado = new PedidoEstadoEvent(
                evento.pedidoId(),
                "PENDIENTE",
                "RESERVADO",
                "Stock reservado para " + evento.cantidad() + " unidad(es) de " + evento.producto(),
                Instant.now(),
                evento.correlationId());

        producer.publicarPedidoEstado(estado);
        log.info("[inventario-group] pedido {} -> RESERVADO", evento.pedidoId());
    }
}
