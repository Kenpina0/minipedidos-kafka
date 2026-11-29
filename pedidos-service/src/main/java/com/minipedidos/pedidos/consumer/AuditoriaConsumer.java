package com.minipedidos.pedidos.consumer;

import com.minipedidos.common.KafkaTopics;
import com.minipedidos.common.event.PedidoCreadoEvent;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;

/**
 * Segundo consumer group sobre el mismo tópico "pedidos-creados".
 * Demuestra el modelo publish/subscribe de Kafka: inventario y auditoría
 * leen el mismo evento de forma independiente sin competir entre sí.
 */
@Component
public class AuditoriaConsumer {

    private static final Logger log = LoggerFactory.getLogger(AuditoriaConsumer.class);

    @KafkaListener(
            topics = KafkaTopics.PEDIDOS_CREADOS,
            groupId = KafkaTopics.GROUP_AUDITORIA,
            containerFactory = "pedidoCreadoKafkaListenerContainerFactory")
    public void auditar(ConsumerRecord<String, PedidoCreadoEvent> record) {
        PedidoCreadoEvent e = record.value();
        log.info("[auditoria-group] pedido={} cliente={} producto={} timestamp={} correlationId={}",
                e.pedidoId(), e.cliente(), e.producto(), e.timestamp(), e.correlationId());
    }
}
