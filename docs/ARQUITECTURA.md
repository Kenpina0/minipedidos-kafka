# Arquitectura de MiniPedidos

Documento de referencia para el EP5 y para la defensa del EP6.

---

## 1. Vista de componentes

```
                       ┌───────────────────────────────────────────────┐
                       │                NAVEGADOR                       │
                       │  Angular 18 · login JWT · panel operativo      │
                       └───────────────┬───────────────────────────────┘
                                       │ HTTPS + Authorization: Bearer
                                       ▼
                       ┌───────────────────────────────────────────────┐
                       │              pedidos-service :8080             │
                       │  JwtAuthFilter → PedidoController → Service    │
                       │  KafkaEventProducer · RabbitPedidoProducer     │
                       └───────┬───────────────────────────┬───────────┘
                               │                           │
             ┌─────────────────▼──────────────┐   ┌────────▼──────────────────┐
             │      KAFKA (3 brokers)         │   │   RABBITMQ (2 nodos)      │
             │  pedidos-creados  P3 · RF3     │   │  pedidos.exchange (direct)│
             │  pedidos-estado   P3 · RF3     │   │  pedidos.topic.exchange   │
             │  *.DLT            P3 · RF3     │   │  3 colas + 3 DLQ          │
             └───────┬───────────────┬────────┘   └────────┬──────────────────┘
                     │               │                     │
        ┌────────────▼──┐   ┌────────▼─────────┐   ┌───────▼────────────┐
        │ inventario-   │   │ auditoria-group  │   │ 3 consumidores     │
        │ group         │   │ (pub/sub)        │   │ Rabbit (concurrency│
        │ → pedidos-    │   │                  │   │ = 2 por cola)      │
        │   estado      │   │                  │   │                    │
        └───────┬───────┘   └──────────────────┘   └────────────────────┘
                │
        ┌───────▼──────────────┐
        │ notificaciones-group │
        └──────────────────────┘

        ┌──────────────────────┐   ┌──────────────────────┐
        │ kafka-admin :8081    │   │ rabbit-admin :8082   │
        │ AdminClient          │   │ AmqpAdmin + REST API │
        └──────────────────────┘   └──────────────────────┘
```

---

## 2. Infraestructura

### 2.1 Kafka con Zookeeper (modo clásico)

Se usa **Zookeeper** (no KRaft) porque la pauta lo exige explícitamente y porque permite
demostrar el quórum de 3 nodos como componente separado del plano de datos.

| Nodo | Rol | Puerto host |
|---|---|---|
| `zookeeper-1..3` | Quórum Zookeeper (elección de líder, metadatos) | 2181 |
| `kafka-1` | Broker 1 | 9092 |
| `kafka-2` | Broker 2 | 9093 |
| `kafka-3` | Broker 3 | 9094 |
| `kafka-ui` | Interfaz de administración | 8085 |

Cada broker anuncia **dos listeners**:

- `INTERNAL://kafka-N:29092` → tráfico entre brokers y microservicios dentro de la red Docker.
- `EXTERNAL://localhost:909N` → acceso desde el host (CLI, Postman, Kafka-UI).

Esta separación es la que evita el error clásico de "el broker se anuncia con un hostname
que el cliente no puede resolver".

Configuraciones del broker orientadas a durabilidad:

```
KAFKA_OFFSETS_TOPIC_REPLICATION_FACTOR=3
KAFKA_TRANSACTION_STATE_LOG_REPLICATION_FACTOR=3
KAFKA_TRANSACTION_STATE_LOG_MIN_ISR=2
KAFKA_MIN_INSYNC_REPLICAS=2
KAFKA_DEFAULT_REPLICATION_FACTOR=3
KAFKA_AUTO_CREATE_TOPICS_ENABLE=false
```

`auto.create.topics.enable=false` es deliberado: la creación de tópicos pasa por el
microservicio de administración, que aplica la configuración correcta. Si se dejara en
`true`, un productor con un typo crearía un tópico con 1 partición y RF 1, arruinando la
garantía de resiliencia.

### 2.2 Tolerancia a fallos

Con 3 brokers, 3 réplicas y `min.insync.replicas=2`:

- Cada partición tiene 1 líder y 2 followers.
- Una escritura se confirma cuando al menos 2 réplicas la tienen (`acks=all`).
- Si cae un broker, el controller elige un nuevo líder entre las réplicas del ISR.
  El productor, con `retries=3` e `idempotence=true`, reintenta sin duplicar.
- Si cayeran **dos** brokers, `min.insync.replicas=2` no se cumple y el productor
  recibe `NotEnoughReplicasException`: se prioriza consistencia sobre disponibilidad
  (comportamiento CP para el tópico).

### 2.3 RabbitMQ en clúster

Dos nodos (`rabbit@rabbitmq-1`, `rabbit@rabbitmq-2`) unidos con el mismo
`RABBITMQ_ERLANG_COOKIE`. El servicio `rabbit-cluster-init` ejecuta:

```bash
rabbitmqctl -n rabbit@rabbitmq-2 stop_app
rabbitmqctl -n rabbit@rabbitmq-2 reset
rabbitmqctl -n rabbit@rabbitmq-2 join_cluster rabbit@rabbitmq-1
rabbitmqctl -n rabbit@rabbitmq-2 start_app
```

y luego declara la topología vía Management HTTP API. La política `ha-all` replica las
colas de negocio en ambos nodos, de modo que la caída de un nodo no pierde mensajes.

**Nota:** en RabbitMQ 3.13 las colas clásicas replicadas están en modo mantenimiento;
en un entorno nuevo se usarían **quorum queues** (`x-queue-type: quorum`). Se documenta
la decisión y se deja `ha-all` porque el clúster de la pauta usa la imagen 3.13 con
comportamiento clásico.

---

## 3. Diseño de los eventos

### 3.1 `PedidoCreadoEvent` (tópico `pedidos-creados`)

```json
{
  "pedidoId": 1001,
  "cliente": "Ana Torres",
  "producto": "Teclado Mecánico",
  "cantidad": 2,
  "estado": "PENDIENTE",
  "timestamp": "2025-11-29T21:15:03.412Z",
  "correlationId": "3f1c9b1e-7a2d-4c1f-9b0e-2f6a1d8c4e11",
  "version": 1
}
```

| Campo | Tipo | Por qué está |
|---|---|---|
| `pedidoId` | `Long` | Identidad del agregado. Es también la **clave** del mensaje → orden por pedido |
| `cliente` | `String` | Necesario para notificar y para auditoría; evita un lookup adicional |
| `producto` | `String` | Dato de la línea de pedido; el consumidor de inventario lo usa para reservar |
| `cantidad` | `int` | Unidades a reservar |
| `estado` | `String` | Estado inicial; permite reconstruir la máquina de estados desde el log |
| `timestamp` | `Instant` | Marca temporal del evento (no del consumo). Base para ventanas y SLA |
| `correlationId` | `String` (UUID) | Trazabilidad end-to-end entre servicios, logs y DLQ |
| `version` | `int` | Versionado del esquema: permite evolución compatible (campo nuevo = versión +1) |

Se usa un **record** de Java: inmutable, serializable por Jackson y con `equals/hashCode`
generados, lo que simplifica tests.

### 3.2 `PedidoEstadoEvent` (tópico `pedidos-estado`)

```json
{
  "pedidoId": 1001,
  "estadoAnterior": "PENDIENTE",
  "estadoNuevo": "RESERVADO",
  "detalle": "Stock reservado para 2 unidades",
  "timestamp": "2025-11-29T21:15:04.019Z",
  "correlationId": "3f1c9b1e-7a2d-4c1f-9b0e-2f6a1d8c4e11"
}
```

Incluye **estado anterior y nuevo** para que el consumidor pueda detectar transiciones
inválidas o fuera de orden sin consultar el estado actual. `detalle` es texto libre para
el operador; no se usa para lógica.

### 3.3 Por qué dos tópicos y no uno

Separar creación de cambios de estado permite:

1. **Retención distinta**: el evento de creación es la fuente de verdad (7 días); los
   cambios de estado son más voluminosos y podrían tener retención menor.
2. **Consumidores distintos**: quien solo notifica no necesita reprocesar creaciones.
3. **Replay selectivo**: se puede reconstruir el estado reproduciendo solo `pedidos-estado`.
4. **Aislamiento de fallos**: un pico de notificaciones no afecta al consumidor de inventario.

---

## 4. Flujo completo de un pedido

1. **Angular** envía `POST /api/pedidos` con `Authorization: Bearer <JWT>`.
2. **`JwtAuthFilter`** valida firma y expiración. Si falla → `401` con cuerpo JSON.
3. **`PedidoController`** valida el payload con Bean Validation (`@NotBlank`, `@Min`).
   Si falla → `400` con el detalle de los campos.
4. **`PedidoService`** asigna `pedidoId` (secuencia atómica), genera `correlationId`,
   guarda el pedido en estado `PENDIENTE` y construye el evento.
5. **`RabbitPedidoProducer`** publica el evento en `pedidos.exchange` con tres routing keys
   (`pedidos.nuevo`, `inventario.reservar`, `notificacion.enviar`).
6. **`KafkaEventProducer`** publica el evento en `pedidos-creados` con clave `pedidoId`
   y `acks=all`. Se registra tópico, partición y offset en el log.
7. El controlador responde **`202 Accepted`** con el `PedidoResponse`.
8. **`InventarioConsumer`** (`inventario-group`) valida el evento, "reserva stock",
   actualiza el estado a `RESERVADO` y publica `PedidoEstadoEvent` en `pedidos-estado`.
9. **`AuditoriaConsumer`** (`auditoria-group`) registra el evento de forma independiente.
10. **`NotificacionesConsumer`** (`notificaciones-group`) consume `pedidos-estado` y
    registra "Notificación enviada" con el `correlationId`.
11. **Angular** refresca cada 3 s y muestra el pedido en `RESERVADO`.

### 4.1 Comportamiento en tiempo real

El panel hace *polling* cada 3 segundos contra `GET /api/pedidos`. Es la forma más simple
de demostrar reactividad sin añadir WebSockets, y refleja el estado que ya propagaron los
consumidores. En una evolución natural se sustituiría por **Server-Sent Events** o
**WebSocket** alimentado por el propio consumidor de `pedidos-estado`.

---

## 5. Manejo de errores

### 5.1 Kafka

```
mensaje ──► @KafkaListener
              │
              ├─ OK ──────────────► offset commit (AckMode.RECORD)
              │
              ├─ IllegalArgumentException / NullPointerException
              │        └─► NO reintentable ──► DeadLetterPublishingRecoverer ──► pedidos-creados.DLT
              │
              └─ otra excepción ──► FixedBackOff(1000 ms, 2 intentos)
                                     ├─ OK en reintento ──► commit
                                     └─ agotado ──► DLT
```

El `DeadLetterPublishingRecoverer` conserva la clave original, de modo que el mensaje
muerto cae en la **misma partición** que el original: el orden se preserva también en el DLT.

### 5.2 RabbitMQ

```
pedidos.exchange ──► pedidos.cola ──► @RabbitListener (concurrency 2)
                                          │
                                          ├─ OK ──► ack
                                          ├─ RuntimeException transitoria ──► retry (3, x2)
                                          └─ AmqpRejectAndDontRequeueException ──► nack sin requeue
                                                                                  └─► pedidos.dlx ──► pedidos.dlq
```

Las cabeceras `x-death` de la DLQ registran `reason`, `count`, `exchange` y `queue`,
lo que permite diagnosticar sin revisar logs.

### 5.3 Cómo demostrarlo en la presentación

| Acción | Resultado esperado |
|---|---|
| `POST /api/pedidos` con `producto = "ERROR"` | Tras 3 intentos, el evento aparece en `pedidos-creados.DLT` |
| `POST /api/pedidos` con `cliente = "ERROR"` | El mensaje aparece en `pedidos.dlq` |
| `POST /api/pedidos` con `cantidad = 0` | `400 Bad Request` con el detalle de validación |
| `GET /api/pedidos` sin token | `401 Unauthorized` |

---

## 6. Consumer groups, lag y operación

Cada grupo tiene **3 miembros** (concurrency 3) y **3 particiones**, por lo que cada
instancia recibe exactamente una partición: reparto perfecto, sin instancias ociosas.

El endpoint `GET /api/kafka/groups/{groupId}/lag` calcula, por partición:

```
lag = logEndOffset - committedOffset
```

Interpretación operativa:

| Síntoma | Causa probable | Acción |
|---|---|---|
| Lag estable y bajo (< 100) | Funcionamiento normal | — |
| Lag creciente sostenido | Consumidores más lentos que productores | Escalar instancias hasta el nº de particiones; optimizar el procesamiento |
| Lag alto y plano con consumidores `Stable` | Un consumidor atascado o partición sin miembro | Revisar logs, reiniciar la instancia |
| `committedOffset` retrocede | Rebalanceo o reset de offsets | Verificar `auto.offset.reset` y la config del grupo |
| Grupo en `Empty` | No hay instancias activas | Levantar el servicio |

Estas métricas permiten **anticipar** problemas: un lag que empieza a crecer de forma
monótona es la señal temprana de que hay que escalar antes de que el SLA se incumpla.

---

## 7. Casos de uso de streaming y ajuste de políticas

| Caso de uso | Por qué streaming | Tópico / grupo | Retención | Cleanup |
|---|---|---|---|---|
| Seguimiento de pedidos en vivo | Muchos eventos pequeños, múltiples consumidores | `pedidos-estado` / `notificaciones-group` | 7 días | `delete` |
| Reserva de inventario | Necesita orden por pedido y reintentos | `pedidos-creados` / `inventario-group` | 7 días | `delete` |
| Auditoría y compliance | Replay histórico, inmutabilidad | `pedidos-creados` / `auditoria-group` | 30 días | `delete` |
| Tabla de estado materializada | Solo interesa el último valor por clave | `pedidos-estado` (variante) | ∞ | `compact` |
| Detección de fraude | Ventanas temporales, correlación | tópico dedicado | 24 h | `delete` |

El panel de administración permite cambiar `retention.ms` y `cleanup.policy` en caliente,
lo que demuestra que la política se ajusta al caso de uso sin recrear el tópico.

---

## 8. Convivencia Kafka + RabbitMQ

No compiten: resuelven problemas distintos.

- **Kafka** es el *log de eventos*. Se usa cuando varios consumidores independientes
  necesitan el mismo hecho, cuando se requiere replay y cuando el volumen es alto.
- **RabbitMQ** es el *enrutador de trabajo*. Se usa cuando cada mensaje debe procesarse
  una sola vez por un consumidor concreto, con enrutamiento por routing key y DLQ por cola.

En MiniPedidos el **mismo hecho de negocio** se publica en ambos: Kafka para el stream
analítico y de estado, Rabbit para las tareas operativas (reservar, notificar). Esto
demuestra que ambos pueden coexistir en la misma arquitectura sin duplicar lógica, porque
la publicación vive en `producer/` y la lógica en `service/`.
