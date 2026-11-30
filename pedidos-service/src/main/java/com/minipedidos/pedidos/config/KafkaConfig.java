package com.minipedidos.pedidos.config;

import com.minipedidos.common.event.PedidoCreadoEvent;
import com.minipedidos.common.event.PedidoEstadoEvent;
import org.apache.kafka.clients.consumer.ConsumerConfig;
import org.apache.kafka.clients.producer.ProducerConfig;
import org.apache.kafka.common.serialization.StringDeserializer;
import org.apache.kafka.common.serialization.StringSerializer;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.config.ConcurrentKafkaListenerContainerFactory;
import org.springframework.kafka.core.*;
import org.springframework.kafka.listener.ContainerProperties;
import org.springframework.kafka.listener.DeadLetterPublishingRecoverer;
import org.springframework.kafka.listener.DefaultErrorHandler;
import org.springframework.kafka.support.serializer.ErrorHandlingDeserializer;
import org.springframework.kafka.support.serializer.JsonDeserializer;
import org.springframework.kafka.support.serializer.JsonSerializer;
import org.springframework.util.backoff.FixedBackOff;

import java.util.HashMap;
import java.util.Map;

/**
 * Configuración completa del cliente Kafka del microservicio de pedidos.
 *
 * Cubre los puntos de la pauta EP5:
 *  - bootstrap servers parametrizables (localhost / clúster Docker)
 *  - serializers y deserializers JSON tipados (DTO)
 *  - idempotencia y acks=all en el productor
 *  - consumer groups explícitos por caso de uso
 *  - manejo de errores con reintentos y Dead Letter Topic (DLT)
 *  - aislamiento read_committed y commit manual por registro
 */
@Configuration
public class KafkaConfig {

    @Value("${spring.kafka.bootstrap-servers}")
    private String bootstrapServers;

    // ------------------------------------------------------------------
    // PRODUCTOR
    // ------------------------------------------------------------------
    @Bean
    public ProducerFactory<String, Object> producerFactory() {
        Map<String, Object> props = new HashMap<>();
        props.put(ProducerConfig.BOOTSTRAP_SERVERS_CONFIG, bootstrapServers);
        props.put(ProducerConfig.KEY_SERIALIZER_CLASS_CONFIG, StringSerializer.class);
        props.put(ProducerConfig.VALUE_SERIALIZER_CLASS_CONFIG, JsonSerializer.class);
        props.put(ProducerConfig.ACKS_CONFIG, "all");
        props.put(ProducerConfig.RETRIES_CONFIG, 3);
        props.put(ProducerConfig.ENABLE_IDEMPOTENCE_CONFIG, true);
        props.put(ProducerConfig.LINGER_MS_CONFIG, 20);
        props.put(ProducerConfig.COMPRESSION_TYPE_CONFIG, "snappy");
        // No se agregan cabeceras de tipo: cada consumidor conoce su DTO.
        props.put(JsonSerializer.ADD_TYPE_INFO_HEADERS, false);
        return new DefaultKafkaProducerFactory<>(props);
    }

    @Bean
    public KafkaTemplate<String, Object> kafkaTemplate(ProducerFactory<String, Object> producerFactory) {
        return new KafkaTemplate<>(producerFactory);
    }

    // ------------------------------------------------------------------
    // CONSUMIDOR: tópico pedidos-creados -> PedidoCreadoEvent
    // ------------------------------------------------------------------
    @Bean
    public ConsumerFactory<String, PedidoCreadoEvent> pedidoCreadoConsumerFactory() {
        return buildConsumerFactory(PedidoCreadoEvent.class);
    }

    @Bean
    public ConcurrentKafkaListenerContainerFactory<String, PedidoCreadoEvent>
    pedidoCreadoKafkaListenerContainerFactory(
            ConsumerFactory<String, PedidoCreadoEvent> pedidoCreadoConsumerFactory,
            KafkaTemplate<String, Object> kafkaTemplate) {

        ConcurrentKafkaListenerContainerFactory<String, PedidoCreadoEvent> factory =
                new ConcurrentKafkaListenerContainerFactory<>();
        factory.setConsumerFactory(pedidoCreadoConsumerFactory);
        factory.setConcurrency(3);
        factory.getContainerProperties().setAckMode(ContainerProperties.AckMode.RECORD);
        factory.setCommonErrorHandler(errorHandler(kafkaTemplate));
        return factory;
    }

    // ------------------------------------------------------------------
    // CONSUMIDOR: tópico pedidos-estado -> PedidoEstadoEvent
    // ------------------------------------------------------------------
    @Bean
    public ConsumerFactory<String, PedidoEstadoEvent> pedidoEstadoConsumerFactory() {
        return buildConsumerFactory(PedidoEstadoEvent.class);
    }

    @Bean
    public ConcurrentKafkaListenerContainerFactory<String, PedidoEstadoEvent>
    pedidoEstadoKafkaListenerContainerFactory(
            ConsumerFactory<String, PedidoEstadoEvent> pedidoEstadoConsumerFactory,
            KafkaTemplate<String, Object> kafkaTemplate) {

        ConcurrentKafkaListenerContainerFactory<String, PedidoEstadoEvent> factory =
                new ConcurrentKafkaListenerContainerFactory<>();
        factory.setConsumerFactory(pedidoEstadoConsumerFactory);
        factory.setConcurrency(3);
        factory.getContainerProperties().setAckMode(ContainerProperties.AckMode.RECORD);
        factory.setCommonErrorHandler(errorHandler(kafkaTemplate));
        return factory;
    }

    // ------------------------------------------------------------------
    // CONSUMIDOR: Dead Letter Topics (pedidos-creados.DLT / pedidos-estado.DLT)
    // Lee el payload como String para poder registrarlo en logs aunque el
    // mensaje original no sea deserializable contra el DTO.
    // ------------------------------------------------------------------
    @Bean
    public ConsumerFactory<String, String> dltConsumerFactory() {
        Map<String, Object> props = new HashMap<>();
        props.put(ConsumerConfig.BOOTSTRAP_SERVERS_CONFIG, bootstrapServers);
        props.put(ConsumerConfig.KEY_DESERIALIZER_CLASS_CONFIG, StringDeserializer.class);
        props.put(ConsumerConfig.VALUE_DESERIALIZER_CLASS_CONFIG, StringDeserializer.class);
        props.put(ConsumerConfig.AUTO_OFFSET_RESET_CONFIG, "earliest");
        props.put(ConsumerConfig.ENABLE_AUTO_COMMIT_CONFIG, false);
        return new DefaultKafkaConsumerFactory<>(props);
    }

    @Bean
    public ConcurrentKafkaListenerContainerFactory<String, String>
    dltKafkaListenerContainerFactory(ConsumerFactory<String, String> dltConsumerFactory) {
        ConcurrentKafkaListenerContainerFactory<String, String> factory =
                new ConcurrentKafkaListenerContainerFactory<>();
        factory.setConsumerFactory(dltConsumerFactory);
        factory.setConcurrency(1);
        factory.getContainerProperties().setAckMode(ContainerProperties.AckMode.RECORD);
        return factory;
    }

    // ------------------------------------------------------------------
    // Helpers
    // ------------------------------------------------------------------
    private <T> ConsumerFactory<String, T> buildConsumerFactory(Class<T> targetType) {
        Map<String, Object> props = new HashMap<>();
        props.put(ConsumerConfig.BOOTSTRAP_SERVERS_CONFIG, bootstrapServers);
        props.put(ConsumerConfig.KEY_DESERIALIZER_CLASS_CONFIG, StringDeserializer.class);
        props.put(ConsumerConfig.VALUE_DESERIALIZER_CLASS_CONFIG, ErrorHandlingDeserializer.class);
        props.put(ErrorHandlingDeserializer.VALUE_DESERIALIZER_CLASS, JsonDeserializer.class.getName());
        props.put(JsonDeserializer.VALUE_DEFAULT_TYPE, targetType.getName());
        props.put(JsonDeserializer.TRUSTED_PACKAGES, "com.minipedidos.common.event,java.time");
        props.put(JsonDeserializer.USE_TYPE_INFO_HEADERS, false);
        props.put(ConsumerConfig.AUTO_OFFSET_RESET_CONFIG, "earliest");
        props.put(ConsumerConfig.ENABLE_AUTO_COMMIT_CONFIG, false);
        props.put(ConsumerConfig.ISOLATION_LEVEL_CONFIG, "read_committed");
        props.put(ConsumerConfig.MAX_POLL_RECORDS_CONFIG, 50);
        return new DefaultKafkaConsumerFactory<>(props);
    }

    /**
     * Reintenta 2 veces con 1s de espera y, si el fallo persiste, publica el
     * mensaje en el tópico "<original>.DLT". Los errores de validación no se
     * reintentan porque nunca van a dejar de fallar.
     */
    private DefaultErrorHandler errorHandler(KafkaTemplate<String, Object> kafkaTemplate) {
        DeadLetterPublishingRecoverer recoverer = new DeadLetterPublishingRecoverer(kafkaTemplate);
        DefaultErrorHandler handler = new DefaultErrorHandler(recoverer, new FixedBackOff(1000L, 2L));
        handler.addNotRetryableExceptions(IllegalArgumentException.class, NullPointerException.class);
        handler.setRetryListeners((record, ex, deliveryAttempt) ->
                org.slf4j.LoggerFactory.getLogger(KafkaConfig.class).warn(
                        "Reintento {} para offset {} del tópico {}: {}",
                        deliveryAttempt, record.offset(), record.topic(), ex.getMessage()));
        return handler;
    }
}
