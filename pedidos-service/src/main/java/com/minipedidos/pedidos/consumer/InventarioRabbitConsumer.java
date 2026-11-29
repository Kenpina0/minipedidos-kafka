package com.minipedidos.pedidos.consumer;

import com.minipedidos.common.event.PedidoCreadoEvent;
import com.minipedidos.pedidos.config.RabbitMQConfig;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.stereotype.Component;

@Component
public class InventarioRabbitConsumer {

    private static final Logger log = LoggerFactory.getLogger(InventarioRabbitConsumer.class);

    @RabbitListener(queues = RabbitMQConfig.QUEUE_INVENTARIO)
    public void reservar(PedidoCreadoEvent pedido) {
        log.info("[Rabbit inventario.cola] Reservando stock pedido={} producto={} cantidad={}",
                pedido.pedidoId(), pedido.producto(), pedido.cantidad());
    }
}
