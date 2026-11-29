package com.minipedidos.pedidos.consumer;

import com.minipedidos.common.KafkaTopics;
import com.minipedidos.common.event.PedidoEstadoEvent;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;

/**
 * Consumidor del grupo "notificaciones-group".
 * Reacciona a los cambios de estado y "envía" la notificación al cliente.
 */
@Component
public class NotificacionesConsumer {

    private static final Logger log = LoggerFactory.getLogger(NotificacionesConsumer.class);

    @KafkaListener(
            topics = KafkaTopics.PEDIDOS_ESTADO,
            groupId = KafkaTopics.GROUP_NOTIFICACIONES,
            containerFactory = "pedidoEstadoKafkaListenerContainerFactory")
    public void notificar(ConsumerRecord<String, PedidoEstadoEvent> record) {
        PedidoEstadoEvent evento = record.value();
        log.info("[notificaciones-group] partición={} offset={} pedido={} {} -> {} | {}",
                record.partition(), record.offset(), evento.pedidoId(),
                evento.estadoAnterior(), evento.estadoNuevo(), evento.detalle());
        // Aquí se integraría el proveedor real de correo/SMS/push.
        log.info("[notificaciones-group] Notificación enviada al cliente del pedido {}",
                evento.pedidoId());
    }
}
