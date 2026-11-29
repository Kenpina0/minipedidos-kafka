package com.minipedidos.pedidos.producer;

import com.minipedidos.common.event.PedidoCreadoEvent;
import com.minipedidos.pedidos.config.RabbitMQConfig;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.stereotype.Service;

/**
 * Productor RabbitMQ. Publica el pedido en las tres colas de negocio a
 * través del exchange direct, usando una routing key distinta por cola.
 */
@Service
public class RabbitPedidoProducer {

    private static final Logger log = LoggerFactory.getLogger(RabbitPedidoProducer.class);

    private final RabbitTemplate rabbitTemplate;

    public RabbitPedidoProducer(RabbitTemplate rabbitTemplate) {
        this.rabbitTemplate = rabbitTemplate;
    }

    public void enviarPedido(PedidoCreadoEvent evento) {
        publicar(RabbitMQConfig.RK_PEDIDOS, evento, "pedidos");
        publicar(RabbitMQConfig.RK_INVENTARIO, evento, "inventario");
        publicar(RabbitMQConfig.RK_NOTIFICACIONES, evento, "notificaciones");
    }

    private void publicar(String routingKey, PedidoCreadoEvent evento, String cola) {
        rabbitTemplate.convertAndSend(RabbitMQConfig.EXCHANGE_PEDIDOS, routingKey, evento);
        log.info("Pedido {} enviado a RabbitMQ cola={} routingKey={}",
                evento.pedidoId(), cola, routingKey);
    }
}
