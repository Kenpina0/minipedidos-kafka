package com.minipedidos.kafkaadmin.service;

import com.minipedidos.kafkaadmin.dto.*;
import org.apache.kafka.clients.admin.*;
import org.apache.kafka.clients.consumer.OffsetAndMetadata;
import org.apache.kafka.common.TopicPartition;
import org.apache.kafka.common.TopicPartitionInfo;
import org.apache.kafka.common.config.ConfigResource;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.util.*;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;

/**
 * Capa de administración de Kafka basada en AdminClient.
 * Implementa el ciclo de vida completo de tópicos y la inspección de
 * consumer groups y su lag.
 */
@Service
public class KafkaAdminService {

    private static final Logger log = LoggerFactory.getLogger(KafkaAdminService.class);
    private static final long TIMEOUT = 15;

    private final AdminClient admin;

    public KafkaAdminService(AdminClient admin) {
        this.admin = admin;
    }

    // ================= TÓPICOS =================

    public List<String> listarTopicos() throws Exception {
        return new ArrayList<>(admin.listTopics().names().get(TIMEOUT, TimeUnit.SECONDS)).stream()
                .sorted()
                .toList();
    }

    public TopicInfo describirTopico(String name) throws Exception {
        TopicDescription desc = admin.describeTopics(List.of(name))
                .allTopicNames().get(TIMEOUT, TimeUnit.SECONDS).get(name);
        if (desc == null) {
            throw new IllegalArgumentException("El tópico no existe: " + name);
        }
        return toTopicInfo(desc);
    }

    public List<TopicInfo> listarTopicosConDetalle() throws Exception {
        Set<String> names = admin.listTopics().names().get(TIMEOUT, TimeUnit.SECONDS);
        Map<String, TopicDescription> descs = admin.describeTopics(names)
                .allTopicNames().get(TIMEOUT, TimeUnit.SECONDS);
        return names.stream().sorted().map(n -> toTopicInfo(descs.get(n))).toList();
    }

    public void crearTopico(TopicRequest request) throws Exception {
        NewTopic newTopic = new NewTopic(request.name(), request.partitions(), request.replicationFactor());
        if (request.configs() != null && !request.configs().isEmpty()) {
            newTopic.configs(request.configs());
        }
        admin.createTopics(List.of(newTopic)).all().get(TIMEOUT, TimeUnit.SECONDS);
        log.info("Tópico creado: {} ({} particiones, RF={})",
                request.name(), request.partitions(), request.replicationFactor());
    }

    public void eliminarTopico(String name) throws Exception {
        admin.deleteTopics(List.of(name)).all().get(TIMEOUT, TimeUnit.SECONDS);
        log.info("Tópico eliminado: {}", name);
    }

    public void aumentarParticiones(String name, int totalPartitions) throws Exception {
        Map<String, NewPartitions> map = Map.of(name, NewPartitions.increaseTo(totalPartitions));
        admin.createPartitions(map).all().get(TIMEOUT, TimeUnit.SECONDS);
        log.info("Particiones del tópico {} aumentadas a {}", name, totalPartitions);
    }

    public Map<String, String> obtenerConfiguraciones(String name) throws Exception {
        ConfigResource resource = new ConfigResource(ConfigResource.Type.TOPIC, name);
        Config config = admin.describeConfigs(List.of(resource))
                .all().get(TIMEOUT, TimeUnit.SECONDS).get(resource);
        Map<String, String> result = new TreeMap<>();
        config.entries().forEach(e -> result.put(e.name(), e.value()));
        return result;
    }

    public void modificarConfiguraciones(String name, Map<String, String> configs) throws Exception {
        ConfigResource resource = new ConfigResource(ConfigResource.Type.TOPIC, name);
        List<AlterConfigOp> ops = configs.entrySet().stream()
                .map(e -> new AlterConfigOp(
                        new ConfigEntry(e.getKey(), e.getValue()),
                        AlterConfigOp.OpType.SET))
                .toList();
        admin.incrementalAlterConfigs(Map.of(resource, ops))
                .all().get(TIMEOUT, TimeUnit.SECONDS);
        log.info("Configuraciones del tópico {} modificadas: {}", name, configs);
    }

    // ================= CONSUMER GROUPS =================

    public List<ConsumerGroupInfo> listarGrupos() throws Exception {
        Collection<ConsumerGroupListing> groups =
                admin.listConsumerGroups().all().get(TIMEOUT, TimeUnit.SECONDS);
        List<ConsumerGroupInfo> result = new ArrayList<>();
        for (ConsumerGroupListing g : groups) {
            result.add(describirGrupo(g.groupId()));
        }
        return result;
    }

    public ConsumerGroupInfo describirGrupo(String groupId) throws Exception {
        ConsumerGroupDescription desc = admin.describeConsumerGroups(List.of(groupId))
                .all().get(TIMEOUT, TimeUnit.SECONDS).get(groupId);
        if (desc == null) {
            throw new IllegalArgumentException("El consumer group no existe: " + groupId);
        }
        List<String> members = desc.members().stream()
                .map(MemberDescription::consumerId).toList();
        List<String> assigned = desc.members().stream()
                .flatMap(m -> m.assignment().topicPartitions().stream())
                .map(tp -> tp.topic() + "-" + tp.partition())
                .sorted().toList();
        return new ConsumerGroupInfo(groupId, desc.state().toString(),
                desc.members().size(), members, assigned);
    }

    public ConsumerLag calcularLag(String groupId) throws Exception {
        Map<TopicPartition, OffsetAndMetadata> committed =
                admin.listConsumerGroupOffsets(groupId)
                        .partitionsToOffsetAndMetadata().get(TIMEOUT, TimeUnit.SECONDS);

        if (committed.isEmpty()) {
            return new ConsumerLag(groupId, 0, List.of());
        }

        Map<TopicPartition, OffsetSpec> request = committed.keySet().stream()
                .collect(Collectors.toMap(tp -> tp, tp -> OffsetSpec.latest()));
        Map<TopicPartition, ListOffsetsResult.ListOffsetsResultInfo> ends =
                admin.listOffsets(request).all().get(TIMEOUT, TimeUnit.SECONDS);

        List<ConsumerLag.LagEntry> entries = new ArrayList<>();
        long total = 0;
        for (Map.Entry<TopicPartition, OffsetAndMetadata> e : committed.entrySet()) {
            TopicPartition tp = e.getKey();
            long committedOffset = e.getValue().offset();
            long end = ends.get(tp).offset();
            long lag = Math.max(0, end - committedOffset);
            total += lag;
            entries.add(new ConsumerLag.LagEntry(tp.topic(), tp.partition(),
                    committedOffset, end, lag));
        }
        entries.sort(Comparator.comparing(ConsumerLag.LagEntry::topic)
                .thenComparingInt(ConsumerLag.LagEntry::partition));
        return new ConsumerLag(groupId, total, entries);
    }

    // ================= Helpers =================

    private TopicInfo toTopicInfo(TopicDescription desc) {
        List<PartitionInfoDto> parts = desc.partitions().stream()
                .map(this::toPartition)
                .toList();
        Map<String, String> configs;
        try {
            configs = obtenerConfiguraciones(desc.name());
        } catch (Exception ex) {
            configs = Map.of();
        }
        long total = contarMensajes(desc.name(), desc.partitions().size());
        return new TopicInfo(desc.name(), desc.isInternal(), desc.partitions().size(), parts, configs, total);
    }

    /**
     * Suma el offset final (log-end offset) de todas las particiones del tópico.
     * Es el número total de mensajes escritos en el tópico.
     */
    private long contarMensajes(String topic, int particiones) {
        try {
            Map<TopicPartition, OffsetSpec> req = new HashMap<>();
            for (int i = 0; i < particiones; i++) {
                req.put(new TopicPartition(topic, i), OffsetSpec.latest());
            }
            Map<TopicPartition, ListOffsetsResult.ListOffsetsResultInfo> res =
                    admin.listOffsets(req).all().get(TIMEOUT, TimeUnit.SECONDS);
            return res.values().stream().mapToLong(ListOffsetsResult.ListOffsetsResultInfo::offset).sum();
        } catch (Exception ex) {
            log.warn("No se pudo contar mensajes de {}: {}", topic, ex.getMessage());
            return -1L;
        }
    }

    private PartitionInfoDto toPartition(TopicPartitionInfo p) {
        return new PartitionInfoDto(
                p.partition(),
                p.leader() == null ? null : p.leader().id(),
                p.replicas().stream().map(n -> n.id()).toList(),
                p.isr().stream().map(n -> n.id()).toList());
    }
}
