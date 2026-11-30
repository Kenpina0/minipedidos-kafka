# MiniPedidos · Plataforma de pedidos en tiempo real con Kafka y RabbitMQ

**Asignatura:** DSY1107 — Desarrollo Cloud Native I
**Evaluación:** EP5 (encargo, 12%) + EP6 (presentación, 18%)
**Stack:** Java 17 · Spring Boot 3.3.5 · Apache Kafka 3.7 · RabbitMQ 3.13 · Angular 18 · Docker Compose

---

## 1. Qué es este proyecto

MiniPedidos es una plataforma de pedidos que demuestra, de punta a punta, cómo conviven
dos tecnologías de mensajería con propósitos distintos dentro de la misma arquitectura:

| Tecnología | Rol en la arquitectura | Por qué |
|---|---|---|
| **Apache Kafka** | *Event streaming* y *log* inmutable de eventos de negocio | Alto throughput, retención configurable, replay, particionado y réplicas para tolerancia a fallos |
| **RabbitMQ** | *Task queue* / enrutamiento de trabajo hacia consumidores concretos | Enrutamiento flexible (direct/topic), acknowledgements por mensaje, DLQ por cola |

El flujo principal es:

```
Cliente (Angular)
   │  POST /api/pedidos  (JWT)
   ▼
pedidos-service ──► Kafka: pedidos-creados (3 particiones × 3 réplicas)
   │                        │
   │                        ├─► inventario-group   → reserva stock → Kafka: pedidos-estado
   │                        └─► auditoria-group    → registra el evento (pub/sub independiente)
   │
   └──────────────► RabbitMQ: pedidos.exchange (direct) ─► pedidos.cola
                                                            inventario.cola
                                                            notificaciones.cola
                                    (cada una con su DLX → DLQ)

Kafka: pedidos-estado ──► notificaciones-group → notifica al cliente
```

---

## 2. Estructura del repositorio

```
minipedidos-kafka/
├── pom.xml                        # POM padre (multi-módulo Maven)
├── common/                        # DTOs, eventos y constantes compartidas
│   └── src/main/java/com/minipedidos/common/
│       ├── dto/                   # PedidoRequest, PedidoResponse
│       ├── event/                 # PedidoCreadoEvent, PedidoEstadoEvent (records)
│       └── KafkaTopics.java       # nombres de tópicos y consumer groups
├── pedidos-service/               # API REST + productores/consumidores Kafka y Rabbit
│   └── src/main/java/com/minipedidos/pedidos/
│       ├── config/                # KafkaConfig, RabbitMQConfig, WebConfig
│       ├── controller/            # PedidoController, AuthController
│       ├── consumer/              # 3 Kafka + 3 Rabbit + DlqRabbitConsumer + KafkaDltConsumer
│       ├── entity/                # PedidoEntity (JPA)
│       ├── repository/            # PedidoRepository (Spring Data JPA)
│       ├── producer/              # KafkaEventProducer, RabbitPedidoProducer
│       ├── service/               # PedidoService (transaccional), JwtService (RS256/HS256)
│       ├── filter/                # JwtAuthFilter
│       └── exception/             # GlobalExceptionHandler
├── kafka-admin-service/           # Administración de Kafka vía AdminClient
├── rabbit-admin-service/          # Administración de RabbitMQ vía AmqpAdmin + HTTP API
├── frontend/                      # Angular 18 (login JWT, pedidos, panel Kafka, panel Rabbit)
├── infra/
│   ├── docker-compose-kafka.yml   # 3 Zookeeper + 3 brokers + Kafka-UI
│   ├── docker-compose-rabbit.yml  # Clúster RabbitMQ de 2 nodos + management
│   ├── docker-compose-db.yml      # PostgreSQL 16 autónomo
│   ├── docker-compose.yml         # Stack completo (+ postgres + keycloak)
│   ├── cloud/                     # Clúster RabbitMQ para AWS EC2 + guía RDS/EC2
│   ├── keycloak/                  # realm-minipedidos.json (IDaaS)
│   ├── kafka/                     # zookeeper-1/2/3.properties + server-1/2/3.properties
│   ├── docker/                    # Dockerfiles de los 3 microservicios
│   └── rabbitmq/                  # rabbitmq.conf, enabled_plugins, init-cluster.sh
├── scripts/                       # Utilidades de demo y operación
└── docs/                          # Arquitectura, mapeo de rúbrica y guion de demo
```

---

## 3. Requisitos

- **Docker Engine 24+** y **Docker Compose v2** (para el stack completo)
- **JDK 17** y **Maven 3.9+** (para compilar/ejecutar sin Docker)
- **Node.js 20+** (solo si se quiere correr el frontend en modo desarrollo)
- ~6 GB de RAM libres (3 brokers + 3 Zookeeper + 2 Rabbit + 3 servicios + frontend)

---

## 4. Levantar todo con Docker Compose

```bash
git clone https://github.com/Kenpina0/minipedidos-kafka.git
cd minipedidos-kafka

# Stack completo (Kafka + RabbitMQ + microservicios + frontend)
docker compose -f infra/docker-compose.yml up -d --build
```

Servicios y URLs:

| Servicio | URL | Credenciales |
|---|---|---|
| Frontend Angular | http://localhost:4200 | `estudiante` / `minipedidos` |
| pedidos-service | http://localhost:8080 | JWT (RS256 o HS256) |
| kafka-admin-service | http://localhost:8081 | — |
| rabbit-admin-service | http://localhost:8082 | — |
| Kafka-UI | http://localhost:8085 | — |
| Keycloak (IDaaS) | http://localhost:8088 | `estudiante` / `minipedidos` |
| PostgreSQL | localhost:5432 | `minipedidos` / `minipedidos` |
| RabbitMQ Management | http://localhost:15672 | `guest` / `guest` |
| RabbitMQ nodo 2 | http://localhost:15673 | `guest` / `guest` |

Una vez arriba, crear los tópicos:

```bash
docker exec kafka-1 kafka-topics.sh --bootstrap-server localhost:9092 \
  --create --if-not-exists --topic pedidos-creados \
  --partitions 3 --replication-factor 3 \
  --config retention.ms=604800000 --config cleanup.policy=delete \
  --config min.insync.replicas=2

docker exec kafka-1 kafka-topics.sh --bootstrap-server localhost:9092 \
  --create --if-not-exists --topic pedidos-estado \
  --partitions 3 --replication-factor 3 \
  --config retention.ms=604800000 --config cleanup.policy=delete \
  --config min.insync.replicas=2
```

O simplemente usar el microservicio de administración:

```bash
curl -X POST http://localhost:8081/api/kafka/topics/bootstrap
```

### Levantar solo la infraestructura

```bash
docker compose -f infra/docker-compose-kafka.yml up -d     # Kafka + Kafka-UI
docker compose -f infra/docker-compose-rabbit.yml up -d    # RabbitMQ clúster
```

---

## 5. Ejecutar sin Docker (modo desarrollo)

```bash
# 1) Compilar
mvn -DskipTests clean package

# 2) Kafka y RabbitMQ deben estar corriendo en localhost:9092 / localhost:5672

# 3) Microservicios
java -jar pedidos-service/target/pedidos-service-1.0.0.jar
java -jar kafka-admin-service/target/kafka-admin-service-1.0.0.jar
java -jar rabbit-admin-service/target/rabbit-admin-service-1.0.0.jar

# 4) Frontend
cd frontend && npm install && npm start     # http://localhost:4200
```

Variables de entorno relevantes:

| Variable | Default | Descripción |
|---|---|---|
| `SERVER_PORT` | 8080 / 8081 / 8082 | Puerto de cada servicio |
| `KAFKA_BOOTSTRAP` | `localhost:9092` | Brokers Kafka (lista separada por comas) |
| `SPRING_RABBITMQ_HOST` | `localhost` | Host RabbitMQ |
| `APP_JWT_SECRET` | *(valor de demo)* | Clave HMAC-SHA256 para firmar/validar JWT |
| `APP_CORS_ALLOWED_ORIGINS` | `http://localhost:4200` | Orígenes permitidos |

---

## 6. API REST

### pedidos-service (8080)

| Método | Ruta | Descripción |
|---|---|---|
| `POST` | `/api/auth/token` | Emite un JWT (`access_token`, `expires_in`, `roles`) |
| `POST` | `/api/pedidos` | Crea un pedido → **202 Accepted**, publica en Kafka y Rabbit |
| `GET` | `/api/pedidos` | Lista los pedidos en memoria |
| `GET` | `/api/pedidos/{id}` | Detalle de un pedido |
| `GET` | `/api/pedidos/public/health` | Healthcheck público |

### kafka-admin-service (8081)

| Método | Ruta | Descripción |
|---|---|---|
| `GET` | `/api/kafka/topics` | Lista tópicos |
| `GET` | `/api/kafka/topics/detalle` | Tópicos con particiones, líder, réplicas, ISR y configs |
| `POST` | `/api/kafka/topics` | Crea tópico (`name`, `partitions`, `replicationFactor`, `configs`) |
| `DELETE` | `/api/kafka/topics/{name}` | Elimina tópico |
| `POST` | `/api/kafka/topics/{name}/partitions?partitions=N` | Aumenta particiones |
| `GET` | `/api/kafka/topics/{name}/configs` | Configuraciones efectivas |
| `PATCH` | `/api/kafka/topics/{name}/configs` | Modifica configuraciones (incremental) |
| `POST` | `/api/kafka/topics/bootstrap` | Crea los 2 tópicos del proyecto con la configuración objetivo |
| `GET` | `/api/kafka/groups` | Consumer groups |
| `GET` | `/api/kafka/groups/{groupId}` | Detalle del grupo (miembros, particiones asignadas) |
| `GET` | `/api/kafka/groups/{groupId}/lag` | Lag por partición (committed vs log-end) |

### rabbit-admin-service (8082)

| Método | Ruta | Descripción |
|---|---|---|
| `GET` | `/api/rabbit/queues` | Colas (nombre, mensajes, consumidores, estado) |
| `POST` | `/api/rabbit/queues` | Crea cola durable (con DLX opcional) |
| `DELETE` | `/api/rabbit/queues/{name}` | Elimina cola |
| `GET` | `/api/rabbit/exchanges` | Exchanges |
| `POST` | `/api/rabbit/exchanges` | Crea exchange (`direct`, `topic`, `fanout`, `headers`) |
| `DELETE` | `/api/rabbit/exchanges/{name}` | Elimina exchange |
| `GET` | `/api/rabbit/bindings` | Bindings |
| `POST` | `/api/rabbit/bindings` | Crea binding |
| `DELETE` | `/api/rabbit/bindings` | Elimina binding |
| `GET` | `/api/rabbit/overview` | Overview del clúster (Management API) |

---

## 7. Decisiones de diseño

### 7.1 Dos tópicos, 3 particiones, 3 réplicas

- **`pedidos-creados`** — evento de creación. Es la fuente de verdad del pedido.
- **`pedidos-estado`** — transiciones de estado (`PENDIENTE → RESERVADO → …`).

**3 particiones** permiten que hasta 3 instancias del mismo consumer group procesen en
paralelo (una partición solo puede ser consumida por un miembro del grupo a la vez).
Con 3 particiones el paralelismo máximo por grupo es 3, y se puede escalar horizontalmente
hasta ese límite sin rebalanceos inútiles.

**3 réplicas** con `min.insync.replicas=2` implican que el clúster tolera la caída de
**un broker** sin perder datos ni detener la escritura: el líder de cada partición se
reasigna a una réplica del ISR y queda al menos un follower sincronizado.

**Clave del mensaje = `pedidoId`**: todos los eventos de un mismo pedido caen en la misma
partición, garantizando orden por pedido sin serializar todo el tópico.

### 7.2 Retención y cleanup policy

`retention.ms=604800000` (7 días) y `cleanup.policy=delete` para los tópicos de negocio:
el caso de uso es *event sourcing* operativo, no una tabla de compactación. Los DLT usan
14 días para permitir análisis de errores posterior. En el panel de administración se
puede cambiar a `compact` para demostrar la modificación en caliente.

### 7.3 Consumer groups

| Grupo | Tópico | Responsabilidad |
|---|---|---|
| `inventario-group` | `pedidos-creados` | Reserva stock y emite `pedidos-estado` |
| `auditoria-group` | `pedidos-creados` | Registro/auditoría independiente (pub/sub) |
| `notificaciones-group` | `pedidos-estado` | Notifica al cliente el cambio de estado |

Cada grupo mantiene sus propios offsets: el mismo evento se procesa tres veces con
propósitos distintos, sin acoplamiento entre ellos.

### 7.4 Manejo de errores

**Kafka** (`KafkaConfig`):
- `ErrorHandlingDeserializer` + `JsonDeserializer` con `VALUE_DEFAULT_TYPE` y
  `USE_TYPE_INFO_HEADERS=false` → un payload corrupto no rompe el contenedor.
- `DefaultErrorHandler` con `FixedBackOff(1000 ms, 2 reintentos)` y
  `DeadLetterPublishingRecoverer` → tras agotar reintentos el evento va a `<tópico>.DLT`.
- `IllegalArgumentException` y `NullPointerException` se marcan como **no reintentables**
  (falla de validación → directo al DLT).
- `AckMode.RECORD` + `enable-auto-commit=false` → el offset solo avanza cuando el
  procesamiento termina correctamente.

**RabbitMQ** (`RabbitMQConfig` + consumidores):
- Cada cola declara `x-dead-letter-exchange` y `x-dead-letter-routing-key`.
- `default-requeue-rejected=false`, `retry.max-attempts=3`, `multiplier=2.0`.
- `AmqpRejectAndDontRequeueException` para errores permanentes → DLQ inmediata.
- Los mensajes de la DLQ conservan las cabeceras `x-death` con el motivo del rechazo.

### 7.5 Separación mensajería / negocio

Los consumidores (`consumer/`) solo traducen el mensaje a una llamada de servicio y
registran el resultado; la lógica de negocio vive en `service/`. Los `@KafkaListener` y
`@RabbitListener` no contienen reglas de negocio, solo validación de payload y delegación.

### 7.6 Seguridad

`JwtAuthFilter` (extiende `OncePerRequestFilter`) intercepta todas las peticiones, excepto
`/api/auth`, `/api/public`, `/actuator`, `/swagger` y `OPTIONS` (CORS), y publica
`usuario` y `roles` como atributos de la request.

`JwtService` trabaja en **dos modos**:

1. **IDaaS real (RS256)** — si `app.jwt.jwk-set-uri` está definido, construye un
   `NimbusJwtDecoder` contra el JWKS de Keycloak y valida firma, expiración e
   `issuer`. Los roles se leen de `realm_access.roles` (Keycloak) o del claim
   plano `roles`.
2. **Demo (HS256)** — si no hay JWKS configurado, valida con la clave compartida
   de jjwt 0.12.6, para que la aplicación siga funcionando sin Keycloak.

El realm `minipedidos` se importa automáticamente al arrancar Keycloak
(`infra/keycloak/realm-minipedidos.json`): roles `USER`/`ADMIN`, usuario
`estudiante` y cliente público `minipedidos-frontend` con *direct access grants*
y PKCE. El frontend obtiene el token real desde
`/realms/minipedidos/protocol/openid-connect/token` y solo cae al emisor demo si
Keycloak no responde.

---

## 8. Scripts de operación

```bash
./scripts/crear-topicos-kafka.sh        # 2 tópicos × 3 particiones × RF 3 + configs
./scripts/describir-topicos.sh          # líder, réplicas, ISR, configs efectivas
./scripts/producir-pedidos.sh 20        # produce 20 pedidos con clave = pedidoId
./scripts/consumer-groups-lag.sh        # grupos, offsets y lag por partición
./scripts/ver-dlq.sh                    # contenido de los DLT/DLQ + x-death y logs
./scripts/desplegar-rabbit-cloud.sh     # despliega el clúster RabbitMQ en AWS EC2
./scripts/inicializar-rabbit-cluster.sh # une los 2 nodos y declara la topología
./scripts/demo-completa.sh              # recorrido end-to-end para el video de EP6
./scripts/levantar-cluster-local.sh     # clúster Kafka nativo sin Docker (ZK + 3 brokers)
```

---

## 9. Documentación adicional

- [`docs/ARQUITECTURA.md`](docs/ARQUITECTURA.md) — diagramas, decisiones y flujo de eventos
- [`docs/MAPEO_RUBRICA_EP5.md`](docs/MAPEO_RUBRICA_EP5.md) — cada ítem de la pauta y dónde está resuelto
- [`docs/MAPEO_RUBRICA_EFT.md`](docs/MAPEO_RUBRICA_EFT.md) — **mapeo de los 12 indicadores de la EFT (20% + 80%)** con evidencia y guion de video
- [`infra/cloud/README.md`](infra/cloud/README.md) — despliegue en AWS Academy: RDS PostgreSQL y clúster RabbitMQ en EC2
- [`docs/COMO_HACERLO_FUNCIONAR.md`](docs/COMO_HACERLO_FUNCIONAR.md) — cómo levantar todo desde cero (Docker y local) + checklist de verificación
- [`docs/GUIA_DEMO_EP6.md`](docs/GUIA_DEMO_EP6.md) — guion paso a paso del video de presentación
- [`docs/presentacion/EP6_MiniPedidos_Kafka.pptx`](docs/presentacion/EP6_MiniPedidos_Kafka.pptx) — deck de 19 diapositivas (9,6 min) con notas del orador
- [`docs/presentacion/EP6_MiniPedidos_Kafka.mp4`](docs/presentacion/EP6_MiniPedidos_Kafka.mp4) — video base con subtítulos quemados para narrar encima
- [`docs/presentacion/DEMO_MiniPedidos_Web.mp4`](docs/presentacion/DEMO_MiniPedidos_Web.mp4) — **demo real de la aplicación web** (4 min): login JWT, pedidos, panel Kafka, panel Rabbit, DLT y DLQ
- [`docs/presentacion/EP6_subtitulos.srt`](docs/presentacion/EP6_subtitulos.srt) — subtítulos del video

---

## 10. Autor

**Kenpina0** — DSY1107 Desarrollo Cloud Native I
