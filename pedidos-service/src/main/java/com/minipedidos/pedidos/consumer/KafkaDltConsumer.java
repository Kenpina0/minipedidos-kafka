package com.minipedidos.pedidos.consumer;

import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;

/**
 * Consumidor de los Dead Letter Topics de Kafka. Registra en los logs de la
 * aplicacion cada mensaje que agoto los reintentos y fue derivado al DLT.
 */
@Component
public class KafkaDltConsumer {

    private static final Logger log = LoggerFactory.getLogger(KafkaDltConsumer.class);

    @KafkaListener(
            topics = {"pedidos-creados.DLT", "pedidos-estado.DLT"},
            groupId = "dlt-monitor-group",
            containerFactory = "dltKafkaListenerContainerFactory")
    public void registrarMensajeMuerto(ConsumerRecord<String, String> record) {
        log.error("[DLT] Mensaje no entregado topico={} particion={} offset={} key={} value={}",
                record.topic(), record.partition(), record.offset(), record.key(), record.value());
    }
}
