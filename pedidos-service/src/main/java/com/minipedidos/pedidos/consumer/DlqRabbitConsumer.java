package com.minipedidos.pedidos.consumer;

import com.minipedidos.pedidos.config.RabbitMQConfig;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;

/**
 * Consumidor de las Dead Letter Queues de RabbitMQ.
 *
 * Su unico proposito es dejar evidencia en los logs de aplicacion de que un
 * mensaje no pudo ser entregado/procesado. No vuelve a publicar el mensaje
 * (evita bucles) y conserva la informacion de la cabecera x-death para saber
 * de que cola/exchange y por que motivo fue rechazado.
 */
@Component
public class DlqRabbitConsumer {

    private static final Logger log = LoggerFactory.getLogger(DlqRabbitConsumer.class);

    @RabbitListener(queues = {
            RabbitMQConfig.DLQ_PEDIDOS,
            RabbitMQConfig.DLQ_INVENTARIO,
            RabbitMQConfig.DLQ_NOTIFICACIONES
    })
    public void registrarMensajeMuerto(Message message) {
        String cola = String.valueOf(message.getMessageProperties().getConsumerQueue());
        String body = new String(message.getBody(), StandardCharsets.UTF_8);
        List<Map<String, ?>> xDeath = message.getMessageProperties().getXDeathHeader();

        log.error("[DLQ] Mensaje no entregado en cola={} body={} x-death={}",
                cola, body, xDeath);
    }
}
