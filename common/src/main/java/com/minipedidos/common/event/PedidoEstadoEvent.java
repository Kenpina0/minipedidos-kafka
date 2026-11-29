package com.minipedidos.common.event;

import java.time.Instant;

/**
 * Evento publicado en el tópico "pedidos-estado" cuando cambia el estado
 * de un pedido (por ejemplo, PENDIENTE -> RESERVADO -> NOTIFICADO).
 */
public record PedidoEstadoEvent(
        Long pedidoId,
        String estadoAnterior,
        String estadoNuevo,
        String detalle,
        Instant timestamp,
        String correlationId
) {
}
