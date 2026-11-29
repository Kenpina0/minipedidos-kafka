package com.minipedidos.pedidos.consumer;

import com.minipedidos.common.event.PedidoCreadoEvent;
import com.minipedidos.pedidos.config.RabbitMQConfig;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.AmqpRejectAndDontRequeueException;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.stereotype.Component;

import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Consumidor RabbitMQ de la cola principal de pedidos.
 *
 * Estrategia de errores:
 *  - Error permanente (cliente "ERROR") -> AmqpRejectAndDontRequeueException,
 *    el mensaje va directo a pedidos.dlq sin reintentos.
 *  - Error temporal (cliente "TEMPORAL") -> RuntimeException; Spring reintenta
 *    según application.yml y, al agotar los intentos, enruta a pedidos.dlq.
 *  - Éxito -> se registra en log el procesamiento.
 */
@Component
public class PedidoRabbitConsumer {

    private static final Logger log = LoggerFactory.getLogger(PedidoRabbitConsumer.class);
    private final Set<Long> intentosTemporales = ConcurrentHashMap.newKeySet();

    @RabbitListener(queues = RabbitMQConfig.QUEUE_PEDIDOS, concurrency = "2")
    public void recibirPedido(PedidoCreadoEvent pedido) {
        log.info("[Rabbit pedidos.cola] hilo={} pedido={} cliente={} producto={} cantidad={}",
                Thread.currentThread().getName(), pedido.pedidoId(), pedido.cliente(),
                pedido.producto(), pedido.cantidad());

        if ("ERROR".equalsIgnoreCase(pedido.cliente())) {
            log.error("[Rabbit pedidos.cola] Error permanente pedido {} -> DLQ", pedido.pedidoId());
            throw new AmqpRejectAndDontRequeueException("Error permanente de procesamiento");
        }

        if ("TEMPORAL".equalsIgnoreCase(pedido.cliente())) {
            if (intentosTemporales.add(pedido.pedidoId())) {
                log.warn("[Rabbit pedidos.cola] Error temporal pedido {} (se reintentará)",
                        pedido.pedidoId());
                throw new RuntimeException("Servicio temporalmente no disponible");
            }
            intentosTemporales.remove(pedido.pedidoId());
            log.info("[Rabbit pedidos.cola] Servicio recuperado, pedido {} procesado",
                    pedido.pedidoId());
            return;
        }

        log.info("[Rabbit pedidos.cola] Pedido {} procesado correctamente", pedido.pedidoId());
    }
}
