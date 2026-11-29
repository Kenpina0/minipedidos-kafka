# Mapeo rúbrica EP5 (12%) — MiniPedidos Kafka + RabbitMQ

**Asignatura:** DSY1107 — Desarrollo Cloud Native I
**Evaluación:** Parcial N°5 (Encargo, 12%)
**Proyecto:** `minipedidos-kafka` (Java 17 + Spring Boot 3.3.5 + Angular 18)
**Repositorio:** https://github.com/Kenpina0/minipedidos-kafka

Este documento traza **cada indicador de la pauta** con el archivo exacto del repositorio que lo evidencia y con el comando que permite comprobarlo en vivo. La idea es que el docente pueda ir de la rúbrica al código sin buscar a ciegas.

---

## 1. Resumen de cumplimiento

| # | Indicador de evaluación | Ponderación | Estado | Evidencia principal |
|---|---|---|---|---|
| 1 | Configuración completa del cliente Kafka (bootstrap, serializers, consumer groups, propiedades avanzadas) | 12 | Cumplido | `pedidos-service/src/main/resources/application.yml`, `config/KafkaConfig.java` |
| 2 | Productores y consumidores que interactúan con **los dos tópicos** usando DTO estructurados | 12 | Cumplido | `producer/KafkaEventProducer.java`, `consumer/InventarioConsumer.java`, `consumer/NotificacionesConsumer.java`, `consumer/AuditoriaConsumer.java` |
| 3 | Microservicio administrador de Kafka (crear, listar, mantener tópicos y configuraciones) | 6 | Cumplido | `kafka-admin-service/**` |
| 4 | Productores Kafka con DTO bien estructurados y serializers adecuados | 14 | Cumplido | `common/event/PedidoCreadoEvent.java`, `KafkaConfig.producerFactory()` |
| 5 | Consumidores con `@KafkaListener` y lógica de negocio separada de la mensajería | 14 | Cumplido | `consumer/*.java` (solo adaptan) + `service/PedidoService.java` (dominio) |
| 6 | Manejo de errores: logging, validación de payloads, reintentos, DLQ | 12 | Cumplido | `KafkaConfig.errorHandler()`, `GlobalExceptionHandler.java`, `consumer/InventarioConsumer.java` |
| 7 | Parámetros de administración de tópicos: retención, cleanup policy, particiones, factor de replicación | 12 | Cumplido | `scripts/crear-topicos-kafka.sh`, `kafka-admin-service` (`TopicRequest`, `KafkaAdminService`) |
| 8 | Consumer groups para balanceo de carga y resiliencia | 12 | Cumplido | `common/KafkaTopics.java`, `KafkaConfig` (`setConcurrency(3)`), `scripts/consumer-groups-lag.sh` |
| 9 | Microservicio/scripts para administrar tópicos **y** consumer groups | 6 | Cumplido | `kafka-admin-service` (`/groups`, `/groups/{id}/lag`) + `scripts/` |
| | **Total** | **100** | | |

Además de la tabla ponderada, la pauta fija **instrucciones específicas** (RabbitMQ, JWT, Docker Compose, frontend, `.gitignore`, compilación y pruebas). Se abordan en la sección 4.

---

## 2. Detalle indicador por indicador

### Indicador 1 — Configuración completa del cliente Kafka (12 pts)

**Qué pide:** conexión a los brokers levantados en Docker Compose, bootstrap servers, serializers, consumer groups y propiedades avanzadas que permitan publicar y consumir desde tópicos con particiones y réplicas definidas.

**Dónde está:**

`pedidos-service/src/main/resources/application.yml`

```yaml
spring:
  kafka:
    bootstrap-servers: ${KAFKA_BOOTSTRAP:localhost:9092}
    producer:
      key-serializer: org.apache.kafka.common.serialization.StringSerializer
      value-serializer: org.springframework.kafka.support.serializer.JsonSerializer
      acks: all
      retries: 3
      properties:
        enable.idempotence: true
        linger.ms: 20
        compression.type: snappy
        max.in.flight.requests.per.connection: 5
    consumer:
      group-id: pedidos-service
      key-deserializer: org.apache.kafka.common.serialization.StringDeserializer
      value-deserializer: org.springframework.kafka.support.serializer.ErrorHandlingDeserializer
      enable-auto-commit: false
      auto-offset-reset: earliest
      isolation.level: read_committed
      properties:
        spring.deserializer.value.delegate.class: org.springframework.kafka.support.serializer.JsonDeserializer
        max.poll.records: 50
    listener:
      ack-mode: record
```

`pedidos-service/src/main/java/com/minipedidos/pedidos/config/KafkaConfig.java` complementa con:

- `ProducerFactory<String, Object>` con `StringSerializer` + `JsonSerializer` y `KafkaTemplate` con `observationEnabled`.
- `buildConsumerFactory(Class<T>)`: `ErrorHandlingDeserializer` + `JsonDeserializer` configurado con `VALUE_DEFAULT_TYPE`, `TRUSTED_PACKAGES=com.minipedidos.common.event,java.time`, `USE_TYPE_INFO_HEADERS=false` (contrato explícito, sin depender de headers del productor).
- Dos `ConcurrentKafkaListenerContainerFactory` (uno por tópico) con `setConcurrency(3)` y `AckMode.RECORD`.

**Cómo se comprueba:** `docker compose -f infra/docker-compose.yml up -d` levanta los 3 brokers; el servicio arranca con `KAFKA_BOOTSTRAP=kafka-1:29092,kafka-2:29092,kafka-3:29092`. Los logs muestran `partitions assigned: [pedidos-creados-0, pedidos-creados-1, pedidos-creados-2]`.

---

### Indicador 2 — Productores y consumidores en los dos tópicos con DTO (12 pts)

**Qué pide:** que el código declare productores y consumidores que interactúen con **ambos** tópicos configurados, con estructuras tipadas y coherencia con la arquitectura.

**Los dos tópicos** (`common/src/main/java/com/minipedidos/common/KafkaTopics.java`):

| Tópico | Rol | Productor | Consumidores |
|---|---|---|---|
| `pedidos-creados` | Evento de dominio: se creó un pedido | `KafkaEventProducer.publicarPedidoCreado()` | `inventario-group` (`InventarioConsumer`), `auditoria-group` (`AuditoriaConsumer`) |
| `pedidos-estado` | Evento de cambio de estado del pedido | `KafkaEventProducer.publicarPedidoEstado()` (invocado por `InventarioConsumer`) | `notificaciones-group` (`NotificacionesConsumer`) |

El flujo encadenado es la prueba de que ambos tópicos se usan de verdad: `POST /api/pedidos` → `pedidos-creados` → `InventarioConsumer` valida y reserva stock → publica en `pedidos-estado` → `NotificacionesConsumer` notifica al cliente.

**Cómo se comprueba:**

```bash
curl -s -X POST http://localhost:8080/api/pedidos -H "Authorization: Bearer $TOKEN" \
  -H 'Content-Type: application/json' \
  -d '{"cliente":"Ana","producto":"Teclado","cantidad":2}'

docker exec kafka-1 kafka-console-consumer.sh --bootstrap-server kafka-1:29092 \
  --topic pedidos-estado --from-beginning --max-messages 1
```

---

### Indicador 3 — Microservicio administrador de Kafka (6 pts)

**Qué pide:** endpoints o clases que permitan crear, listar y mantener tópicos y configuraciones básicas, como capa de gestión sólida.

**Dónde está:** `kafka-admin-service` (puerto 8081), construido sobre `org.apache.kafka.clients.admin.AdminClient`.

| Método | Endpoint | Operación AdminClient |
|---|---|---|
| GET | `/api/kafka/health` | `describeCluster` |
| GET | `/api/kafka/topics` | `listTopics` + `describeTopics` |
| GET | `/api/kafka/topics/detalle` | tópicos + particiones + líder/réplicas/ISR + configs |
| GET | `/api/kafka/topics/{name}` | `describeTopics` |
| POST | `/api/kafka/topics` | `createTopics` (particiones, RF, configs) |
| DELETE | `/api/kafka/topics/{name}` | `deleteTopics` |
| POST | `/api/kafka/topics/{name}/partitions` | `createPartitions` |
| GET | `/api/kafka/topics/{name}/configs` | `describeConfigs` |
| PATCH | `/api/kafka/topics/{name}/configs` | `incrementalAlterConfigs` |
| POST | `/api/kafka/topics/bootstrap` | crea los 2 tópicos + 2 DLT con la topología objetivo |

**Cómo se comprueba:**

```bash
curl -s -X POST localhost:8081/api/kafka/topics -H 'Content-Type: application/json' \
  -d '{"nombre":"demo-topic","particiones":3,"replicas":3,
       "configs":{"cleanup.policy":"compact","retention.ms":"604800000"}}'

curl -s -X PATCH localhost:8081/api/kafka/topics/demo-topic/configs \
  -H 'Content-Type: application/json' -d '{"retention.ms":"172800000"}'

curl -s -X DELETE localhost:8081/api/kafka/topics/demo-topic
```

---

### Indicador 4 — Productores Kafka con DTO y serializers (14 pts)

**Qué pide:** productores correctamente implementados, con DTO claros, serializers adecuados y lógica alineada al diseño.

**DTO de evento** (`common/src/main/java/com/minipedidos/common/event/PedidoCreadoEvent.java`):

```java
public record PedidoCreadoEvent(
        Long pedidoId,
        String cliente,
        String producto,
        int cantidad,
        String estado,
        Instant timestamp,
        String correlationId,
        int version) {
    public static final int CURRENT_VERSION = 1;
}
```

Cada campo tiene justificación de diseño documentada en `docs/ARQUITECTURA.md`: `pedidoId` es la **clave** del mensaje (garantiza orden por pedido dentro de la partición), `correlationId` permite trazar el mismo pedido entre RabbitMQ y Kafka, `timestamp` es del dominio (no del broker) y `version` habilita evolución del esquema.

**Productor** (`producer/KafkaEventProducer.java`): usa `KafkaTemplate<String, Object>` con clave `pedidoId`, registra callback `whenComplete` con tópico, partición, offset y clave en el log (trazabilidad operativa), y separa el envío en dos métodos, uno por tópico.

**Cómo se comprueba:** `scripts/producir-pedidos.sh 20` envía 20 pedidos con clave explícita y se observa en Kafka-UI cómo se distribuyen entre las 3 particiones.

---

### Indicador 5 — Consumidores con `@KafkaListener` y separación de lógica (14 pts)

**Qué pide:** consumidores que procesen eventos de forma coherente con los flujos de negocio, con `@KafkaListener` o equivalente, y con **clara separación entre lógica de dominio y mensajería**.

**Dónde está:**

| Consumidor | Grupo | Tópico | Responsabilidad |
|---|---|---|---|
| `InventarioConsumer` | `inventario-group` | `pedidos-creados` | Valida payload, reserva stock, actualiza estado y emite `PedidoEstadoEvent` |
| `AuditoriaConsumer` | `auditoria-group` | `pedidos-creados` | Registro de auditoría independiente (mismo tópico, otro grupo → fan-out) |
| `NotificacionesConsumer` | `notificaciones-group` | `pedidos-estado` | Notifica al cliente el nuevo estado |

La separación se materializa así: los consumidores **solo** reciben, validan y delegan; la lógica de negocio vive en `service/PedidoService.java` y en los métodos de dominio, y la infraestructura (factories, error handler, DLT) vive en `config/KafkaConfig.java`. Ningún `@KafkaListener` contiene reglas de negocio complejas ni conoce detalles de serialización.

**Cómo se comprueba:** `scripts/consumer-groups-lag.sh` muestra los 3 grupos con 3 miembros cada uno y una partición asignada por miembro.

---

### Indicador 6 — Manejo de errores (12 pts)

**Qué pide:** logging, validación de payloads y control de reintentos que aseguren que un mensaje defectuoso no interrumpa el sistema.

**Tres capas:**

1. **Validación en el borde** — `PedidoRequest` con `@NotBlank`, `@Size(max=80/120)`, `@Min(1)`; `GlobalExceptionHandler` traduce a `400` con detalle por campo. Un payload inválido nunca llega al tópico.
2. **Validación en el consumidor** — `InventarioConsumer` verifica nulos/vacíos y lanza `IllegalArgumentException` (no reintentable) cuando `producto == "ERROR"`, lo que envía el mensaje directo a la DLT.
3. **Reintentos + DLT** — `KafkaConfig.errorHandler()`:

```java
DeadLetterPublishingRecoverer recoverer = new DeadLetterPublishingRecoverer(kafkaTemplate);
DefaultErrorHandler handler = new DefaultErrorHandler(recoverer, new FixedBackOff(1000L, 2L));
handler.addNotRetryableExceptions(IllegalArgumentException.class, NullPointerException.class);
```

Es decir: 2 reintentos con 1 s de espera, excepciones de negocio no se reintentan, y todo lo que agota los reintentos va a `pedidos-creados.DLT` / `pedidos-estado.DLT` con log de error contextual.

**Cómo se comprueba:**

```bash
# Fuerza el error: producto "ERROR" → DLT
curl -X POST localhost:8080/api/pedidos -H "Authorization: Bearer $TOKEN" \
  -H 'Content-Type: application/json' \
  -d '{"cliente":"Carlos","producto":"ERROR","cantidad":1}'

scripts/ver-dlq.sh    # muestra el mensaje en pedidos-creados.DLT y las DLQ de Rabbit
```

---

### Indicador 7 — Parámetros de administración de tópicos (12 pts)

**Qué pide:** retención, cleanup policy, número de particiones y factor de replicación ajustados a los requerimientos de cada flujo.

**Dónde está:** `scripts/crear-topicos-kafka.sh` y el endpoint `POST /api/kafka/topics`.

| Parámetro | `pedidos-creados` | `pedidos-estado` | DLT | Justificación |
|---|---|---|---|---|
| `partitions` | 3 | 3 | 3 | Permite 3 consumidores en paralelo por grupo; deja margen de crecimiento |
| `replication.factor` | 3 | 3 | 3 | Tolera la caída de 1 broker sin perder datos |
| `min.insync.replicas` | 2 | 2 | 2 | Con `acks=all` evita confirmar escrituras en un solo nodo |
| `retention.ms` | 604 800 000 (7 días) | 604 800 000 (7 días) | 1 209 600 000 (14 días) | 7 días cubre reproceso y auditoría; la DLT se guarda el doble para análisis de incidentes |
| `cleanup.policy` | `delete` | `delete` | `delete` | Flujo de eventos por tiempo, no estado compactado |
| `compression.type` | `snappy` | `snappy` | `snappy` | Menos red y disco con bajo costo de CPU |
| `segment.ms` | 3 600 000 | 3 600 000 | 3 600 000 | Segmentos de 1 h facilitan la retención y el borrado |

**Cómo se comprueba:** `scripts/describir-topicos.sh` ejecuta `kafka-topics.sh --describe` y `kafka-configs.sh --describe --all`.

---

### Indicador 8 — Consumer groups (12 pts)

**Qué pide:** grupos configurados que permitan balanceo de carga y procesamiento resiliente, con responsabilidades divididas según el caso de uso.

**Diseño:**

- **Balanceo horizontal:** cada `ConcurrentKafkaListenerContainerFactory` fija `setConcurrency(3)` y los tópicos tienen 3 particiones → 3 hilos/instancias consumen en paralelo, una partición por hilo. Al escalar a 3 réplicas del servicio, cada instancia toma una partición.
- **Resiliencia:** si una instancia muere, el group coordinator reasigna sus particiones a las sobrevivientes (rebalanceo); con `AckMode.RECORD` y `enable-auto-commit=false` no se pierden offsets confirmados.
- **Fan-out por responsabilidad:** `inventario-group` y `auditoria-group` leen el **mismo** tópico con grupos distintos, de modo que ambos reciben todos los eventos (patrón publish/subscribe), mientras que dentro de cada grupo la carga se reparte.

| Grupo | Tópico | Miembros esperados | Responsabilidad |
|---|---|---|---|
| `inventario-group` | `pedidos-creados` | 3 | Reserva de stock |
| `auditoria-group` | `pedidos-creados` | 3 | Auditoría |
| `notificaciones-group` | `pedidos-estado` | 3 | Notificación al cliente |

**Cómo se comprueba:** `scripts/consumer-groups-lag.sh` y `GET /api/kafka/groups/{id}/lag`, que entrega offset actual, offset final, lag por partición y lag total.

---

### Indicador 9 — Administración de tópicos y consumer groups (6 pts)

**Qué pide:** microservicio o scripts que permitan crear, actualizar o inspeccionar tópicos **y grupos de consumidores**, de forma controlada y replicable.

**Dónde está:** además de los endpoints de tópicos del indicador 3, `kafka-admin-service` expone:

| Método | Endpoint | Operación |
|---|---|---|
| GET | `/api/kafka/groups` | `listConsumerGroups` + estado y número de miembros |
| GET | `/api/kafka/groups/{id}` | `describeConsumerGroups` (miembros, asignaciones, host) |
| GET | `/api/kafka/groups/{id}/lag` | `listConsumerGroupOffsets` + `listOffsets` → lag por partición |

Y los scripts reproducibles: `crear-topicos-kafka.sh`, `describir-topicos.sh`, `consumer-groups-lag.sh`, `ver-dlq.sh`, `producir-pedidos.sh`, `demo-completa.sh`.

---

## 3. Trazabilidad del flujo completo (para la demo)

```
Angular (login JWT) → POST /api/pedidos
        │
        ├── RabbitMQ  pedidos.exchange ──► pedidos.cola ──► PedidoRabbitConsumer
        │                                   ├─► inventario.cola
        │                                   └─► notificaciones.cola
        │                                   (fallo → pedidos.dlx → pedidos.dlq)
        │
        └── Kafka  pedidos-creados (3P/3R)
                     ├── inventario-group ──► reserva stock ──► pedidos-estado (3P/3R)
                     │                                            └── notificaciones-group
                     ├── auditoria-group
                     └── fallo → reintentos (2 × 1 s) → pedidos-creados.DLT
```

---

## 4. Instrucciones específicas de la pauta

| Requisito de la pauta | Dónde se cumple | Estado |
|---|---|---|
| Backend: varios microservicios Java + Spring Boot | `pedidos-service`, `kafka-admin-service`, `rabbit-admin-service` + módulo `common` | Cumplido |
| Frontend: componente Angular | `frontend/` (Angular 18, standalone, lazy loading) | Cumplido |
| El código compila y sigue buenas prácticas | `mvn clean package` → BUILD SUCCESS; separación controller/service/producer/consumer/config/dto | Cumplido |
| Responde a pruebas básicas | 12 pruebas unitarias en `pedidos-service/src/test` (servicio, JWT, validación) | Cumplido |
| Frontend completo, modular, sin errores de compilación | `npx ng build --configuration production` → OK, 4 vistas lazy | Cumplido |
| Filtros que validen el JWT del IDaaS | `filter/JwtAuthFilter.java` (401 JSON, roles en contexto) | Cumplido |
| Frontend con login y JWT en las llamadas | `core/auth.service.ts`, `core/auth.interceptor.ts`, `pages/login.component.ts` | Cumplido |
| `.gitignore` por tecnología | `.gitignore` raíz (Java/Maven + Node/Angular + IDE) y `frontend/.gitignore` | Cumplido |
| Productores y consumidores RabbitMQ | `producer/RabbitPedidoProducer.java`, `consumer/PedidoRabbitConsumer.java`, `InventarioRabbitConsumer.java`, `NotificacionRabbitConsumer.java` | Cumplido |
| Mensajes no entregados a DLQ + log | `config/RabbitMQConfig.java` (DLX/DLQ por cola), `AmqpRejectAndDontRequeueException`, `spring.rabbitmq.listener.simple.retry` | Cumplido |
| Microservicio administrador RabbitMQ (colas, exchanges, bindings) | `rabbit-admin-service` (`/api/rabbit/queues`, `/exchanges`, `/bindings`) | Cumplido |
| docker-compose clúster RabbitMQ | `infra/docker-compose-rabbit.yml` (2 nodos + `init-cluster.sh` + política `ha-all`) | Cumplido |
| docker-compose Kafka con Zookeeper y brokers | `infra/docker-compose-kafka.yml` (3 Zookeeper + 3 brokers) | Cumplido |
| docker-compose Kafka-UI | `infra/docker-compose-kafka.yml` (servicio `kafka-ui`, puerto 8085) | Cumplido |

### Nota sobre la base de datos cloud

La pauta menciona la integración con la base de datos cloud definida en la evaluación anterior (entidades, repositorios y propiedades de conexión). En esta entrega el almacén de pedidos es **en memoria** (`ConcurrentHashMap` en `PedidoService`), decisión deliberada para que la demo de streaming sea reproducible sin depender de credenciales de un proveedor. El punto de extensión está aislado en un solo método (`crearPedido`/`actualizarEstado`), por lo que sustituirlo por un `JpaRepository` solo requiere agregar la dependencia y la entidad, sin tocar productores ni consumidores. Si el docente exige persistencia cloud para esta nota, es el único ajuste pendiente.

---

## 5. Guion mínimo de verificación (5 minutos)

```bash
# 1) Levantar todo
docker compose -f infra/docker-compose.yml up -d --build

# 2) Crear topología (3 particiones, RF 3, retención)
bash scripts/crear-topicos-kafka.sh

# 3) Verificar tópicos y configuración
bash scripts/describir-topicos.sh

# 4) Obtener JWT y crear pedidos
TOKEN=$(curl -s -X POST localhost:8080/api/auth/token -H 'Content-Type: application/json' \
  -d '{"usuario":"estudiante","password":"minipedidos"}' | jq -r .access_token)
bash scripts/producir-pedidos.sh 20

# 5) Ver grupos y lag
bash scripts/consumer-groups-lag.sh

# 6) Provocar errores y ver DLQ/DLT
curl -s -X POST localhost:8080/api/pedidos -H "Authorization: Bearer $TOKEN" \
  -H 'Content-Type: application/json' -d '{"cliente":"Carlos","producto":"ERROR","cantidad":1}'
bash scripts/ver-dlq.sh

# 7) Administración en vivo
curl -s localhost:8081/api/kafka/topics/detalle | jq
curl -s localhost:8082/api/rabbit/overview | jq
```

Abrir además `http://localhost:8085` (Kafka-UI), `http://localhost:15672` (RabbitMQ Management) y `http://localhost:4200` (Angular) para la demostración visual.
