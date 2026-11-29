package com.minipedidos.pedidos.consumer;

import com.minipedidos.common.event.PedidoCreadoEvent;
import com.minipedidos.pedidos.config.RabbitMQConfig;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.stereotype.Component;

@Component
public class NotificacionRabbitConsumer {

    private static final Logger log = LoggerFactory.getLogger(NotificacionRabbitConsumer.class);

    @RabbitListener(queues = RabbitMQConfig.QUEUE_NOTIFICACIONES)
    public void notificar(PedidoCreadoEvent pedido) {
        log.info("[Rabbit notificaciones.cola] Notificación preparada para cliente={} pedido={}",
                pedido.cliente(), pedido.pedidoId());
    }
}
