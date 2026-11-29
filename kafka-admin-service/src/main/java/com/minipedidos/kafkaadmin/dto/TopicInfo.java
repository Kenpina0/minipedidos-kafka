package com.minipedidos.kafkaadmin.dto;

import java.util.List;
import java.util.Map;

/** Vista completa de un tópico: particiones, réplicas, ISR y configuraciones. */
public record TopicInfo(
        String name,
        boolean internal,
        int partitionCount,
        List<PartitionInfoDto> partitions,
        Map<String, String> configs,
        long messageCount
) {
}
