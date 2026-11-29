package com.minipedidos.pedidos.config;

import org.springframework.amqp.core.*;
import org.springframework.amqp.support.converter.Jackson2JsonMessageConverter;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Topología RabbitMQ del sistema MiniPedidos.
 *
 * - 3 colas de negocio, cada una con su propia Dead Letter Queue.
 * - 1 exchange direct (enrutamiento por routing key exacta).
 * - 1 exchange topic (enrutamiento por patrón) para demostrar ambos tipos.
 *
 * Esta topología convive con Kafka sin interferencias: RabbitMQ sigue
 * resolviendo el procesamiento de pedidos y Kafka aporta el streaming de
 * eventos y la analítica en tiempo real.
 */
@Configuration
public class RabbitMQConfig {

    // ---------- Cola de pedidos ----------
    public static final String EXCHANGE_PEDIDOS = "pedidos.exchange";
    public static final String QUEUE_PEDIDOS = "pedidos.cola";
    public static final String RK_PEDIDOS = "pedidos.nuevo";

    public static final String DLX_PEDIDOS = "pedidos.dlx";
    public static final String DLQ_PEDIDOS = "pedidos.dlq";
    public static final String RK_DLQ_PEDIDOS = "pedidos.error";

    // ---------- Cola de inventario ----------
    public static final String QUEUE_INVENTARIO = "inventario.cola";
    public static final String RK_INVENTARIO = "inventario.reservar";
    public static final String DLX_INVENTARIO = "inventario.dlx";
    public static final String DLQ_INVENTARIO = "inventario.dlq";
    public static final String RK_DLQ_INVENTARIO = "inventario.error";

    // ---------- Cola de notificaciones ----------
    public static final String QUEUE_NOTIFICACIONES = "notificaciones.cola";
    public static final String RK_NOTIFICACIONES = "notificacion.enviar";
    public static final String DLX_NOTIFICACIONES = "notificaciones.dlx";
    public static final String DLQ_NOTIFICACIONES = "notificaciones.dlq";
    public static final String RK_DLQ_NOTIFICACIONES = "notificacion.error";

    // ---------- Exchange topic ----------
    public static final String EXCHANGE_TOPIC = "pedidos.topic.exchange";

    // ==================================================================
    // Colas de negocio (con Dead Letter Exchange configurado)
    // ==================================================================
    @Bean
    public Queue pedidosQueue() {
        return QueueBuilder.durable(QUEUE_PEDIDOS)
                .deadLetterExchange(DLX_PEDIDOS)
                .deadLetterRoutingKey(RK_DLQ_PEDIDOS)
                .build();
    }

    @Bean
    public Queue inventarioQueue() {
        return QueueBuilder.durable(QUEUE_INVENTARIO)
                .deadLetterExchange(DLX_INVENTARIO)
                .deadLetterRoutingKey(RK_DLQ_INVENTARIO)
                .build();
    }

    @Bean
    public Queue notificacionesQueue() {
        return QueueBuilder.durable(QUEUE_NOTIFICACIONES)
                .deadLetterExchange(DLX_NOTIFICACIONES)
                .deadLetterRoutingKey(RK_DLQ_NOTIFICACIONES)
                .build();
    }

    // ==================================================================
    // Exchanges
    // ==================================================================
    @Bean
    public DirectExchange pedidosExchange() {
        return new DirectExchange(EXCHANGE_PEDIDOS, true, false);
    }

    @Bean
    public TopicExchange pedidosTopicExchange() {
        return new TopicExchange(EXCHANGE_TOPIC, true, false);
    }

    // ==================================================================
    // Bindings del exchange direct
    // ==================================================================
    @Bean
    public Binding pedidosBinding(Queue pedidosQueue, DirectExchange pedidosExchange) {
        return BindingBuilder.bind(pedidosQueue).to(pedidosExchange).with(RK_PEDIDOS);
    }

    @Bean
    public Binding inventarioBinding(Queue inventarioQueue, DirectExchange pedidosExchange) {
        return BindingBuilder.bind(inventarioQueue).to(pedidosExchange).with(RK_INVENTARIO);
    }

    @Bean
    public Binding notificacionesBinding(Queue notificacionesQueue, DirectExchange pedidosExchange) {
        return BindingBuilder.bind(notificacionesQueue).to(pedidosExchange).with(RK_NOTIFICACIONES);
    }

    // ==================================================================
    // Bindings del exchange topic (patrones)
    // ==================================================================
    @Bean
    public Binding pedidosTopicBinding(Queue pedidosQueue, TopicExchange pedidosTopicExchange) {
        return BindingBuilder.bind(pedidosQueue).to(pedidosTopicExchange).with("pedidos.#");
    }

    @Bean
    public Binding notificacionesTopicBinding(Queue notificacionesQueue, TopicExchange pedidosTopicExchange) {
        return BindingBuilder.bind(notificacionesQueue).to(pedidosTopicExchange).with("notificacion.*");
    }

    // ==================================================================
    // Dead Letter Exchanges y Dead Letter Queues
    // ==================================================================
    @Bean
    public DirectExchange pedidosDlx() {
        return new DirectExchange(DLX_PEDIDOS, true, false);
    }

    @Bean
    public Queue pedidosDlq() {
        return QueueBuilder.durable(DLQ_PEDIDOS).build();
    }

    @Bean
    public Binding pedidosDlqBinding() {
        return BindingBuilder.bind(pedidosDlq()).to(pedidosDlx()).with(RK_DLQ_PEDIDOS);
    }

    @Bean
    public DirectExchange inventarioDlx() {
        return new DirectExchange(DLX_INVENTARIO, true, false);
    }

    @Bean
    public Queue inventarioDlq() {
        return QueueBuilder.durable(DLQ_INVENTARIO).build();
    }

    @Bean
    public Binding inventarioDlqBinding() {
        return BindingBuilder.bind(inventarioDlq()).to(inventarioDlx()).with(RK_DLQ_INVENTARIO);
    }

    @Bean
    public DirectExchange notificacionesDlx() {
        return new DirectExchange(DLX_NOTIFICACIONES, true, false);
    }

    @Bean
    public Queue notificacionesDlq() {
        return QueueBuilder.durable(DLQ_NOTIFICACIONES).build();
    }

    @Bean
    public Binding notificacionesDlqBinding() {
        return BindingBuilder.bind(notificacionesDlq()).to(notificacionesDlx()).with(RK_DLQ_NOTIFICACIONES);
    }

    // ==================================================================
    // Conversión JSON para los mensajes RabbitMQ
    // ==================================================================
    @Bean
    public Jackson2JsonMessageConverter jacksonMessageConverter() {
        return new Jackson2JsonMessageConverter();
    }
}
