package com.minipedidos.kafkaadmin.dto;

import java.util.List;

/** Información de una partición: líder, réplicas e in-sync replicas. */
public record PartitionInfoDto(
        int partition,
        Integer leader,
        List<Integer> replicas,
        List<Integer> isr
) {
}
