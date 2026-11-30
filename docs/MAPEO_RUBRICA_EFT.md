# Mapeo de la rúbrica EFT DSY1107 — MiniPedidos

Documento de trazabilidad entre **cada indicador de la rúbrica** y la
implementación concreta en el repositorio, más la evidencia que se debe mostrar
en el video de defensa individual.

Ponderación total: **20% encargo + 80% defensa individual**.

| # | Indicador | Peso | Estado | Dónde está implementado |
|---|---|---|---:|---|
| 1 | Backend compila y tests pasan | 11% | ✅ | `mvn clean package` + 14 tests |
| 2 | Frontend compila y todas las vistas cargan | 9% | ✅ | `ng build` + 4 vistas lazy |
| 3 | IDaaS real en frontend | 6% | ✅ | `auth.service.ts` + `idaas.config.ts` |
| 4 | IDaaS real validado en backend | 6% | ✅ | `JwtService` (RS256/JWKS) + `JwtAuthFilter` |
| 5 | Base de datos en la nube | 6% | ✅ | `PedidoEntity` + `PedidoRepository` + RDS/EC2 |
| 6 | Clúster RabbitMQ en la nube | 8% | ✅ | `infra/cloud/docker-compose-rabbit-cloud.yml` |
| 7 | Integración RabbitMQ (productor/consumidor) | 12% | ✅ | `RabbitPedidoProducer` + `PedidoRabbitConsumer` |
| 8 | DLQ y registro en logs | 6% | ✅ | `DlqRabbitConsumer` + `KafkaDltConsumer` |
| 9 | Administración RabbitMQ completa | 6% | ✅ | `RabbitAdminController` (colas/exchanges/bindings) |
| 10 | Kafka con 3 Zookeeper + 3 brokers | 15% | ✅ | `docker-compose-kafka.yml` + `zookeeper-*.properties` |
| 11 | Integración Kafka (productor/consumidor) | 10% | ✅ | `KafkaEventProducer` + 3 consumer groups |
| 12 | Administración Kafka completa | 5% | ✅ | `KafkaAdminController` (crear/modificar/eliminar) |

---

## 1. Backend compila y pruebas pasan (11%)

**Comando:**

```bash
mvn -B clean package
```

**Resultado verificado:**

```
pedidos-service ....... SUCCESS
kafka-admin-service ... SUCCESS
rabbit-admin-service .. SUCCESS
BUILD SUCCESS
```

**Pruebas (14 en total):**

| Clase | Tests | Qué valida |
|---|---:|---|
| `PedidoServiceTest` | 5 | creación, listado, cambio de estado, fallo de Kafka con pedido ya persistido |
| `JwtServiceTest` | 3 | emisión y validación HS256, token inválido |
| `PedidoRequestValidationTest` | 4 | Bean Validation del payload |
| `PedidoRepositoryTest` | 2 | `@DataJpaTest` con H2: guardado y consultas por estado |

**Evidencia en video:** ejecutar `mvn -B clean package` y mostrar el
`BUILD SUCCESS` con el conteo `Tests run: 14, Failures: 0, Errors: 0`.

---

## 2. Frontend compila y todas las vistas cargan (9%)

**Comando:**

```bash
cd frontend && npm ci && npx ng build --configuration production
```

**Resultado verificado:** bundle generado en
`frontend/dist/minipedidos-frontend`, con 4 chunks lazy:

- `login-component`
- `dashboard-component`
- `kafka-component`
- `rabbit-component`

**Evidencia en video:** `ng build` sin errores + navegación por las 4 vistas en
`http://localhost:4200`.

---

## 3. IDaaS real en el frontend (6%)

**Archivos:**

- `frontend/src/app/core/idaas.config.ts` — configuración del endpoint OIDC.
- `frontend/src/app/core/auth.service.ts` — login contra Keycloak con
  `grant_type=password`, `client_id=minipedidos-frontend`, y fallback explícito
  a un emisor demo **solo** si Keycloak no responde (status 0/404/502/503).

```ts
export const IDAAS = {
  enabled: true,
  tokenUrl: 'http://localhost:8088/realms/minipedidos/protocol/openid-connect/token',
  clientId: 'minipedidos-frontend',
  demoTokenUrl: '/api/auth/token'
};
```

El servicio expone una señal `modo` con valor `IDaaS` o `DEMO`, que la vista de
login muestra en pantalla: en la demo se ve claramente **“Modo: IDaaS”**.

**Evidencia en video:** login con `estudiante / minipedidos`, mostrar en
DevTools → Network la petición a
`/realms/minipedidos/protocol/openid-connect/token` y el `access_token`
devuelto; decodificar el JWT y mostrar `"alg": "RS256"` e `iss` de Keycloak.

---

## 4. IDaaS real validado en el backend (6%)

**Archivos:**

- `pedidos-service/.../service/JwtService.java` — doble modo:
  - Si `app.jwt.jwk-set-uri` está configurado, construye un
    `NimbusJwtDecoder.withJwkSetUri(...)` y valida **RS256** contra el JWKS de
    Keycloak, verificando además el `issuer`.
  - Si el token es HS256, usa el parser de `jjwt` con la clave compartida
    (modo demo).
- `pedidos-service/.../filter/JwtAuthFilter.java` — extrae `usuario` y `roles`
  (soporta `roles` plano y `realm_access.roles` de Keycloak) y los deja en
  atributos del request.
- `infra/docker-compose.yml` — variables:
  `JWT_JWK_SET_URI=http://keycloak:8080/realms/minipedidos/protocol/openid-connect/certs`
  y `JWT_ISSUER=http://localhost:8088/realms/minipedidos`.

**Evidencia en video:** tomar el token RS256 del paso 3 y llamar
`GET /api/pedidos` con `Authorization: Bearer <token>` → **200**. Luego alterar
un carácter del token → **401**.

---

## 5. Base de datos en la nube (6%)

**Antes:** `PedidoService` usaba `ConcurrentHashMap` + `AtomicLong` (memoria).

**Ahora:**

- `pedidos-service/.../entity/PedidoEntity.java` — `@Entity` con
  `@GeneratedValue(IDENTITY)`, índices por `cliente` y `estado`, y
  `correlation_id` único.
- `pedidos-service/.../repository/PedidoRepository.java` —
  `JpaRepository<PedidoEntity, Long>` con `findAllByOrderByPedidoIdAsc()` y
  `findByEstadoOrderByPedidoIdAsc()`.
- `PedidoService` — `@Transactional`, guarda primero en la base y usa el id
  generado por PostgreSQL para construir el evento.
- `application.yml` — datasource por variables de entorno (`DB_URL`, `DB_USER`,
  `DB_PASSWORD`, `JPA_DDL_AUTO`), pool Hikari configurable.
- `infra/docker-compose-db.yml` — PostgreSQL 16 autónomo.
- `infra/docker-compose.yml` — servicio `postgres` con healthcheck y volumen
  `postgres-data`.
- `infra/cloud/README.md` — guía para **RDS** (opción A) y **PostgreSQL en EC2**
  (opción B).

**Evidencia en video (la más importante del indicador):**

1. Crear un pedido con `curl`.
2. `docker compose restart pedidos-service`.
3. Volver a consultar el pedido → **sigue existiendo** (no era memoria).
4. `psql`/DBeaver mostrando la fila en la tabla `pedidos`.
5. Consola RDS con la instancia en estado **Available**.

---

## 6. Clúster RabbitMQ en la nube (8%)

**Archivos:**

- `infra/cloud/docker-compose-rabbit-cloud.yml` — 2 nodos
  `rabbitmq:3.13-management`, cookie Erlang compartida, puertos 5672/15672 y
  5673/15673, healthchecks, volúmenes persistentes y un servicio efímero
  `rabbit-cluster-init`.
- `infra/cloud/rabbitmq.conf` — descubrimiento de clúster por lista fija
  (`rabbit@rabbit1`, `rabbit@rabbit2`).
- `infra/cloud/init-cluster.sh` — ejecuta `rabbitmqctl join_cluster` y muestra
  `cluster_status`.
- `scripts/desplegar-rabbit-cloud.sh` — crea Security Group, lanza EC2 Ubuntu,
  instala Docker, copia `infra/cloud` y levanta el clúster; imprime IP y URLs.

**Evidencia en video:**

```bash
docker compose -f docker-compose-rabbit-cloud.yml ps
docker exec minipedidos-rabbit1-cloud rabbitmqctl cluster_status
```

Debe mostrar `rabbit@rabbit1` y `rabbit@rabbit2` en **Disk Nodes** y
**Running Nodes**, más la Management UI en `http://<IP>:15672` con los 2 nodos.

---

## 7. Integración RabbitMQ (12%)

- `RabbitMQConfig` declara 3 colas de negocio (`pedidos.queue`,
  `inventario.queue`, `notificaciones.queue`), 3 DLQ, un exchange directo, un
  exchange DLX y sus bindings.
- `RabbitPedidoProducer` publica `PedidoCreadoEvent` en `pedidos.queue`.
- `PedidoRabbitConsumer` consume y actualiza el estado del pedido; ante
  `cliente=ERROR` lanza `AmqpRejectAndDontRequeueException` → DLX → `pedidos.dlq`.
- `InventarioConsumer` y `NotificacionConsumer` completan los 3 consumidores.

**Evidencia en video:** Management UI → **Queues** mostrando las 3 colas con
consumidores activos, y publish/consume en vivo.

---

## 8. DLQ y registro en logs (6%)

**Antes:** existía la infraestructura DLQ pero **ningún consumidor** dejaba
evidencia en logs.

**Ahora:**

- `pedidos-service/.../consumer/DlqRabbitConsumer.java` — `@RabbitListener` sobre
  las 3 DLQ; registra con `log.error` el cuerpo del mensaje y la cabecera
  `x-death` (cola original, motivo, conteo).
- `pedidos-service/.../consumer/KafkaDltConsumer.java` — `@KafkaListener` sobre
  `pedidos-creados.DLT` y `pedidos-estado.DLT`; registra cada mensaje no
  procesable.
- `KafkaConfig` — `dltKafkaListenerContainerFactory` con deserializadores
  String para inspeccionar el mensaje muerto tal cual.
- `scripts/ver-dlq.sh` — inspecciona DLT y DLQ y explica los logs esperados.

**Evidencia en video:**

```bash
curl -X POST .../api/pedidos -d '{"cliente":"ERROR","producto":"Mouse","cantidad":1}'
curl -X POST .../api/pedidos -d '{"cliente":"Carlos","producto":"ERROR","cantidad":1}'
docker compose logs pedidos-service | grep -E '\[DLQ\]|\[DLT\]'
./scripts/ver-dlq.sh
```

Se deben ver líneas `[DLQ] ... x-death=[...]` y `[DLT] ...`, y mensajes
acumulados en `pedidos.dlq` y `pedidos-creados.DLT`.

---

## 9. Administración RabbitMQ completa (6%)

`rabbit-admin-service` expone:

| Operación | Endpoint |
|---|---|
| Listar colas | `GET /api/rabbit/queues` |
| Crear cola | `POST /api/rabbit/queues` |
| Eliminar cola | `DELETE /api/rabbit/queues/{name}` |
| Listar exchanges | `GET /api/rabbit/exchanges` |
| Crear exchange | `POST /api/rabbit/exchanges` |
| Eliminar exchange | `DELETE /api/rabbit/exchanges/{name}` |
| Listar bindings | `GET /api/rabbit/bindings` |
| Crear binding | `POST /api/rabbit/bindings` |
| Eliminar binding | `DELETE /api/rabbit/bindings` |
| Overview | `GET /api/rabbit/overview` |

**Evidencia en video:** la sección 9 de `scripts/demo-completa.sh` crea cola,
exchange y binding, los lista y luego los elimina.

---

## 10. Kafka con 3 Zookeeper + 3 brokers (15%)

**Antes:** `infra/kafka/zookeeper.properties` era de un solo nodo y los
`server-*.properties` apuntaban solo a `localhost:2181`.

**Ahora:**

- `infra/kafka/zookeeper.properties`, `zookeeper-2.properties`,
  `zookeeper-3.properties` — cada uno con `dataDir` propio, `clientPort`
  2181/2182/2183 y la lista completa `server.1/2/3` con sus puertos de quórum
  (2888/3888, 2889/3889, 2890/3890).
- `infra/kafka/server-1/2/3.properties` — `zookeeper.connect` apunta a los
  **tres** Zookeeper.
- `infra/docker-compose-kafka.yml` — 3 contenedores Zookeeper + 3 brokers
  Confluent 7.6.1 + `kafka-ui`.
- `scripts/levantar-cluster-local.sh` — arranca los 3 ZK (escribiendo `myid`),
  los 3 brokers, espera a que haya 3 brokers registrados, comprueba `ruok` en
  2181/2182/2183 y crea los tópicos.

**Evidencia en video:**

```bash
docker compose -f infra/docker-compose-kafka.yml ps          # 3 zk + 3 kafka + ui
docker exec kafka-1 kafka-topics --bootstrap-server kafka-1:9092 \
  --describe --topic pedidos-creados
docker exec kafka-1 zookeeper-shell zookeeper-1:2181 ls /brokers/ids
```

`/brokers/ids` debe devolver `[1, 2, 3]`, y el describe debe mostrar
**3 particiones con 3 réplicas y 3 ISR**.

---

## 11. Integración Kafka (10%)

- `KafkaEventProducer` publica `PedidoCreadoEvent` en `pedidos-creados` y los
  cambios de estado en `pedidos-estado`, con clave = `pedidoId` (orden por
  partición).
- 3 consumer groups: `inventario-group`, `auditoria-group`,
  `notificaciones-group`.
- Tópicos con 3 particiones, factor de réplica 3 y `min.insync.replicas=2`.

**Evidencia en video:** `kafka-ui` en `http://localhost:8090` mostrando tópicos,
particiones, réplicas, mensajes y lag por consumer group.

---

## 12. Administración Kafka completa (5%)

`kafka-admin-service` expone:

| Operación | Endpoint |
|---|---|
| Listar tópicos | `GET /api/kafka/topics` |
| Detalle (particiones/ISR) | `GET /api/kafka/topics/detalle` |
| Describir tópico | `GET /api/kafka/topics/{name}` |
| **Crear tópico** | `POST /api/kafka/topics` |
| **Aumentar particiones** | `POST /api/kafka/topics/{name}/partitions?partitions=N` |
| **Modificar configuraciones** | `PATCH /api/kafka/topics/{name}/configs` |
| **Eliminar tópico** | `DELETE /api/kafka/topics/{name}` |
| Consumer groups | `GET /api/kafka/groups` |
| Lag por grupo | `GET /api/kafka/groups/{groupId}/lag` |

**Evidencia en video:** sección 8 de `scripts/demo-completa.sh`: crea un tópico
con 3 particiones y RF 3, lo lleva a 6 particiones, modifica `retention.ms` y lo
elimina.

---

## Checklist de entrega

- [ ] `mvn -B clean package` → BUILD SUCCESS, 14 tests OK.
- [ ] `ng build --configuration production` → sin errores, 4 vistas lazy.
- [ ] Repositorio en GitHub con historial de commits significativo.
- [ ] URL del repositorio copiada en **AVA**.
- [ ] URL del repositorio enviada por **correo al docente**.
- [ ] Video individual de defensa (80%) cubriendo los 12 indicadores.
- [ ] Evidencias de nube guardadas en `docs/evidencias/` antes de que expire el
      laboratorio AWS Academy.

## Guion sugerido del video (orden óptimo)

1. **Arquitectura** (1 min): mostrar el diagrama y los 3 microservicios.
2. **Backend** (2 min): `mvn clean package`, tests, estructura de paquetes.
3. **Frontend** (1 min): `ng build`, navegación por las 4 vistas.
4. **IDaaS** (2 min): login Keycloak, JWT RS256, 401 vs 200.
5. **Base de datos** (2 min): crear pedido, reiniciar, sigue estando, `psql`.
6. **Kafka** (3 min): 3 ZK + 3 brokers, `cluster_status`, describe del tópico,
   kafka-ui, consumer groups y lag.
7. **RabbitMQ** (2 min): colas, exchanges, bindings, Management UI.
8. **DLQ/DLT** (2 min): forzar fallo, mostrar logs y mensajes muertos.
9. **Administración** (2 min): CRUD de tópicos y de colas/exchanges/bindings.
10. **Nube** (2 min): RDS + EC2 con el clúster RabbitMQ.
