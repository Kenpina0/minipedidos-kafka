package com.minipedidos.common.dto;

import java.time.Instant;

/** DTO de salida devuelto por la API REST de pedidos. */
public record PedidoResponse(
        Long pedidoId,
        String cliente,
        String producto,
        int cantidad,
        String estado,
        Instant timestamp,
        String correlationId
) {
}
