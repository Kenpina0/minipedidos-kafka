package com.minipedidos.pedidos.producer;

import com.minipedidos.common.KafkaTopics;
import com.minipedidos.common.event.PedidoCreadoEvent;
import com.minipedidos.common.event.PedidoEstadoEvent;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Service;

/**
 * Productor Kafka tipado. Usa el pedidoId como clave para garantizar que
 * todos los eventos de un mismo pedido se escriban en la misma partición
 * y conserven el orden.
 */
@Service
public class KafkaEventProducer {

    private static final Logger log = LoggerFactory.getLogger(KafkaEventProducer.class);

    private final KafkaTemplate<String, Object> kafkaTemplate;

    public KafkaEventProducer(KafkaTemplate<String, Object> kafkaTemplate) {
        this.kafkaTemplate = kafkaTemplate;
    }

    public void publicarPedidoCreado(PedidoCreadoEvent evento) {
        enviar(KafkaTopics.PEDIDOS_CREADOS, evento.pedidoId().toString(), evento);
    }

    public void publicarPedidoEstado(PedidoEstadoEvent evento) {
        enviar(KafkaTopics.PEDIDOS_ESTADO, evento.pedidoId().toString(), evento);
    }

    private void enviar(String topico, String clave, Object evento) {
        kafkaTemplate.send(topico, clave, evento)
                .whenComplete((result, error) -> {
                    if (error != null) {
                        log.error("Error publicando en Kafka tópico={} clave={}: {}",
                                topico, clave, error.getMessage());
                    } else {
                        log.info("Evento publicado en Kafka tópico={} partición={} offset={} clave={}",
                                result.getRecordMetadata().topic(),
                                result.getRecordMetadata().partition(),
                                result.getRecordMetadata().offset(),
                                clave);
                    }
                });
    }
}
