package com.minipedidos.common;

/**
 * Nombres canónicos de tópicos y grupos de consumidores usados por todos
 * los microservicios. Centralizarlos evita errores de tipeo entre módulos.
 */
public final class KafkaTopics {

    private KafkaTopics() {
    }

    public static final String PEDIDOS_CREADOS = "pedidos-creados";
    public static final String PEDIDOS_ESTADO = "pedidos-estado";
    public static final String PEDIDOS_CREADOS_DLT = "pedidos-creados.DLT";
    public static final String PEDIDOS_ESTADO_DLT = "pedidos-estado.DLT";

    public static final String GROUP_INVENTARIO = "inventario-group";
    public static final String GROUP_NOTIFICACIONES = "notificaciones-group";
    public static final String GROUP_AUDITORIA = "auditoria-group";
}
