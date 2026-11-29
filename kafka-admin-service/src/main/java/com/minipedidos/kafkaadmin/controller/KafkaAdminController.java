package com.minipedidos.kafkaadmin.controller;

import com.minipedidos.kafkaadmin.dto.*;
import com.minipedidos.kafkaadmin.service.KafkaAdminService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

/**
 * API REST de administración de Kafka.
 * Permite gestionar tópicos, particiones, configuraciones y consumer groups.
 */
@RestController
@RequestMapping("/api/kafka")
public class KafkaAdminController {

    private final KafkaAdminService service;

    public KafkaAdminController(KafkaAdminService service) {
        this.service = service;
    }

    @GetMapping("/health")
    public Map<String, Object> health() {
        return Map.of("servicio", "kafka-admin-service", "estado", "UP");
    }

    // ---------------- TÓPICOS ----------------

    @GetMapping("/topics")
    public List<String> listar() throws Exception {
        return service.listarTopicos();
    }

    @GetMapping("/topics/detalle")
    public List<TopicInfo> listarDetalle() throws Exception {
        return service.listarTopicosConDetalle();
    }

    @GetMapping("/topics/{name}")
    public TopicInfo describir(@PathVariable String name) throws Exception {
        return service.describirTopico(name);
    }

    @PostMapping("/topics")
    public ResponseEntity<Map<String, Object>> crear(@Valid @RequestBody TopicRequest request)
            throws Exception {
        service.crearTopico(request);
        return ResponseEntity.status(HttpStatus.CREATED).body(Map.of(
                "mensaje", "Tópico creado",
                "topico", request.name(),
                "particiones", request.partitions(),
                "replicas", request.replicationFactor()));
    }

    @DeleteMapping("/topics/{name}")
    public Map<String, Object> eliminar(@PathVariable String name) throws Exception {
        service.eliminarTopico(name);
        return Map.of("mensaje", "Tópico eliminado", "topico", name);
    }

    @PostMapping("/topics/{name}/partitions")
    public Map<String, Object> aumentarParticiones(@PathVariable String name,
                                                   @RequestParam int partitions) throws Exception {
        service.aumentarParticiones(name, partitions);
        return Map.of("mensaje", "Particiones actualizadas",
                "topico", name, "particiones", partitions);
    }

    @GetMapping("/topics/{name}/configs")
    public Map<String, String> configs(@PathVariable String name) throws Exception {
        return service.obtenerConfiguraciones(name);
    }

    @PatchMapping("/topics/{name}/configs")
    public Map<String, Object> modificarConfigs(@PathVariable String name,
                                                @RequestBody Map<String, String> configs)
            throws Exception {
        service.modificarConfiguraciones(name, configs);
        return Map.of("mensaje", "Configuraciones actualizadas",
                "topico", name, "configs", configs);
    }

    /**
     * Crea los dos tópicos del sistema con la configuración exigida:
     * 3 particiones, 3 réplicas, retención y cleanup policy.
     */
    @PostMapping("/topics/bootstrap")
    public Map<String, Object> bootstrap() throws Exception {
        Map<String, String> configs = Map.of(
                "retention.ms", "604800000",
                "cleanup.policy", "delete",
                "min.insync.replicas", "2",
                "segment.ms", "3600000");
        service.crearTopico(new TopicRequest("pedidos-creados", 3, (short) 3, configs));
        service.crearTopico(new TopicRequest("pedidos-estado", 3, (short) 3, configs));
        return Map.of("mensaje", "Tópicos base creados",
                "topicos", List.of("pedidos-creados", "pedidos-estado"),
                "particiones", 3, "replicas", 3, "configs", configs);
    }

    // ---------------- CONSUMER GROUPS ----------------

    @GetMapping("/groups")
    public List<ConsumerGroupInfo> grupos() throws Exception {
        return service.listarGrupos();
    }

    @GetMapping("/groups/{groupId}")
    public ConsumerGroupInfo grupo(@PathVariable String groupId) throws Exception {
        return service.describirGrupo(groupId);
    }

    @GetMapping("/groups/{groupId}/lag")
    public ConsumerLag lag(@PathVariable String groupId) throws Exception {
        return service.calcularLag(groupId);
    }
}
