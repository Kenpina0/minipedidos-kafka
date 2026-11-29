package com.minipedidos.common.event;

import java.time.Instant;

/**
 * Evento de dominio publicado en el tópico "pedidos-creados".
 * Es un contrato tipado (DTO) compartido entre productores y consumidores.
 *
 * La clave del mensaje Kafka es el pedidoId, de modo que todos los eventos
 * de un mismo pedido caen en la misma partición y conservan su orden.
 */
public record PedidoCreadoEvent(
        Long pedidoId,
        String cliente,
        String producto,
        int cantidad,
        String estado,
        Instant timestamp,
        String correlationId,
        int version
) {
    public static final int CURRENT_VERSION = 1;
}
