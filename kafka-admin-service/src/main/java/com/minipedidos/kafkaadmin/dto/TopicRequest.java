package com.minipedidos.kafkaadmin.dto;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;

import java.util.Map;

/**
 * Solicitud de creación de un tópico Kafka.
 * Permite fijar particiones, factor de replicación y configuraciones
 * avanzadas (retention.ms, cleanup.policy, min.insync.replicas, etc.).
 */
public record TopicRequest(
        @NotBlank(message = "El nombre del tópico es obligatorio")
        @Pattern(regexp = "[a-zA-Z0-9._-]+", message = "Nombre de tópico inválido")
        String name,

        @Min(value = 1, message = "Debe existir al menos 1 partición")
        int partitions,

        @Min(value = 1, message = "El factor de replicación mínimo es 1")
        short replicationFactor,

        Map<String, String> configs
) {
}
