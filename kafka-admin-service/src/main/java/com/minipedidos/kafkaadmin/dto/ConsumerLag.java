package com.minipedidos.kafkaadmin.dto;

import java.util.List;

/** Lag por partición de un consumer group. */
public record ConsumerLag(
        String groupId,
        long totalLag,
        List<LagEntry> partitions
) {
    public record LagEntry(
            String topic,
            int partition,
            long committedOffset,
            long logEndOffset,
            long lag
    ) {
    }
}
