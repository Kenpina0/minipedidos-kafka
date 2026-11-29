package com.minipedidos.kafkaadmin.dto;

import java.util.List;

/** Resumen de un consumer group y de las particiones que tiene asignadas. */
public record ConsumerGroupInfo(
        String groupId,
        String state,
        int memberCount,
        List<String> members,
        List<String> assignedPartitions
) {
}
