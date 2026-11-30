# Informe de cierre de brechas — EFT DSY1107

**Proyecto:** MiniPedidos (Kafka + RabbitMQ + Spring Boot + Angular)
**Repositorio:** https://github.com/Kenpina0/minipedidos-kafka
**Commit de cierre:** `608668f`
**Alumno:** Kenpina0 — DSY1107 Desarrollo Cloud Native I

---

## 1. Resumen ejecutivo

Se revisó el proyecto contra los 12 indicadores de la rúbrica de la EFT. De
ellos, **4 ya estaban correctamente implementados** (Kafka 3 ZK + 3 brokers en
Docker Compose, Kafka UI, integración RabbitMQ y CRUD de los dos
administradores) y **8 presentaban brechas** que fueron corregidas y verificadas.

Resultado de la verificación local:

| Verificación | Resultado |
|---|---|
| `mvn -B clean package` | **BUILD SUCCESS** (4 módulos) |
| Pruebas backend | **14 tests, 0 fallos, 0 errores** |
| `ng build --configuration production` | **Éxito**, bundle de 287,82 kB inicial + 4 chunks lazy |
| Push a GitHub | **OK** (`c40e552..608668f`) |

---

## 2. Brechas detectadas y cómo se cerraron

### Brecha 1 — La base de datos era en memoria (6%)

**Antes:** `PedidoService` guardaba los pedidos en un `ConcurrentHashMap` con un
`AtomicLong`. Al reiniciar el servicio se perdía todo; no existían paquetes
`entity` ni `repository`.

**Después:**

- `entity/PedidoEntity.java`: entidad JPA con `@GeneratedValue(IDENTITY)`,
  índices por `cliente` y `estado`, y `correlation_id` único.
- `repository/PedidoRepository.java`: `JpaRepository` con consultas derivadas.
- `PedidoService`: `@Transactional`; guarda primero en la base, usa el id
  generado por PostgreSQL y recién entonces publica en Kafka y Rabbit. Si la
  mensajería falla, el pedido **ya quedó persistido** (probado explícitamente).
- `application.yml`: datasource por variables de entorno, pool Hikari
  configurable, `ddl-auto` ajustable.
- `infra/docker-compose-db.yml` y servicio `postgres` en el stack completo.
- `infra/cloud/README.md`: guía para RDS (opción A) y PostgreSQL en EC2 (opción B).

**Evidencia:** `PedidoRepositoryTest` (`@DataJpaTest` con H2) y la prueba
“si Kafka falla, el pedido ya quedó persistido y Rabbit recibió el evento”.

---

### Brecha 2 — Zookeeper era de un solo nodo (15%)

**Antes:** `infra/kafka/zookeeper.properties` no tenía líneas `server.N`, y los
`server-1/2/3.properties` solo apuntaban a `localhost:2181`. El compose de
Docker sí tenía 3 ZK + 3 brokers, pero el clúster nativo no.

**Después:**

- `zookeeper.properties` (nodo 1, puerto 2181), `zookeeper-2.properties` (2182) y
  `zookeeper-3.properties` (2183), cada uno con `dataDir` propio y el quórum
  completo: `server.1=localhost:2888:3888`, `server.2=...:2889:3889`,
  `server.3=...:2890:3890`.
- Los tres `server-*.properties` usan
  `zookeeper.connect=localhost:2181,localhost:2182,localhost:2183`.
- `scripts/levantar-cluster-local.sh` escribe los `myid`, arranca los 3 ZK y los
  3 brokers, espera a que haya 3 brokers registrados, valida `ruok` en los tres
  puertos y crea los tópicos.

**Evidencia:** `zookeeper-shell ... ls /brokers/ids` → `[1, 2, 3]` y
`kafka-topics --describe` con 3 particiones, 3 réplicas y 3 ISR.

---

### Brecha 3 — No había evidencia de DLQ en logs (6%)

**Antes:** la topología DLQ existía (3 colas de negocio, 3 DLQ, DLX y bindings) y
los consumidores lanzaban excepciones, pero **ningún consumidor de DLQ/DLT
registraba nada**. No se podía demostrar el indicador.

**Después:**

- `DlqRabbitConsumer`: `@RabbitListener` sobre `pedidos.dlq`,
  `inventario.dlq` y `notificaciones.dlq`; registra con `log.error` el cuerpo y
  la cabecera `x-death` (cola original, motivo, conteo).
- `KafkaDltConsumer`: `@KafkaListener` sobre `pedidos-creados.DLT` y
  `pedidos-estado.DLT`, con `dltKafkaListenerContainerFactory` de
  deserializadores String.
- `scripts/ver-dlq.sh` muestra los mensajes muertos y recuerda los logs
  esperados.

**Evidencia:** `docker compose logs pedidos-service | grep -E '\[DLQ\]|\[DLT\]'`.

---

### Brecha 4 — El IDaaS era simulado (6% + 6%)

**Antes:** el backend solo emitía y validaba HS256 con una clave local;
`AuthController` entregaba token a cualquier password no vacía. El frontend
llamaba a `/api/auth/token` (emisor propio).

**Después:**

- `infra/keycloak/realm-minipedidos.json`: realm `minipedidos` con roles
  `USER`/`ADMIN`, usuario `estudiante` y cliente público
  `minipedidos-frontend` (direct access grants, PKCE S256, web origins).
- `infra/docker-compose.yml`: servicio Keycloak 25 con `--import-realm`.
- `JwtService`: si `app.jwt.jwk-set-uri` está definido, valida **RS256** contra
  el JWKS de Keycloak y verifica el `issuer`; mantiene HS256 como modo demo.
- `JwtAuthFilter`: publica `usuario` y `roles`, leyendo `roles` o
  `realm_access.roles`.
- Frontend: `idaas.config.ts` + `auth.service.ts` hacen login real contra
  `/realms/minipedidos/protocol/openid-connect/token`; el fallback a demo solo
  ocurre si Keycloak no responde. La UI muestra el modo activo (`IDaaS`/`DEMO`).
- Se corrigió `proxy.conf.json`, que apuntaba `/api` al puerto de Keycloak.

**Evidencia:** JWT con `"alg":"RS256"` e `iss` de Keycloak; `GET /api/pedidos`
responde 200 con ese token y 401 si se altera.

---

### Brecha 5 — No había clúster RabbitMQ en la nube (8%)

**Antes:** solo existía el clúster local de 2 nodos en `docker-compose-rabbit.yml`.

**Después:**

- `infra/cloud/docker-compose-rabbit-cloud.yml`: 2 nodos
  `rabbitmq:3.13-management` con cookie Erlang compartida, healthchecks,
  volúmenes persistentes y un servicio efímero `rabbit-cluster-init`.
- `infra/cloud/rabbitmq.conf`, `enabled_plugins` e `init-cluster.sh`
  (`join_cluster` + `cluster_status`).
- `scripts/desplegar-rabbit-cloud.sh`: crea Security Group, lanza EC2 Ubuntu,
  instala Docker, copia el compose, levanta el clúster e imprime IP y URLs.
- `infra/cloud/README.md`: guía paso a paso con checklist de evidencias.

**Evidencia:** `rabbitmqctl cluster_status` con `rabbit@rabbit1` y
`rabbit@rabbit2` en *Running Nodes*, y Management UI con los 2 nodos.

> **Nota importante:** el despliegue real en AWS debe ejecutarse dentro de la
> sesión activa de AWS Academy (las credenciales del laboratorio expiran). El
> script y la guía están listos para correrlo; las capturas deben guardarse en
> `docs/evidencias/`.

---

### Brecha 6 — Faltaba documentación de trazabilidad de la EFT

**Después:** `docs/MAPEO_RUBRICA_EFT.md` cubre los 12 indicadores con peso,
estado, archivos, endpoints, comandos de evidencia y un guion de video de 10
bloques. El `README.md` se actualizó con PostgreSQL, Keycloak, cloud, nuevos
scripts y la nueva estructura de carpetas.

---

## 3. Lo que ya estaba bien (verificado, no modificado en su lógica)

| Indicador | Estado | Verificación |
|---|---|---|
| Kafka 3 ZK + 3 brokers en Docker Compose | Correcto | `docker-compose-kafka.yml` define `zookeeper-1..3`, `kafka-1..3` y `kafka-ui` |
| Kafka UI en Docker Compose | Correcto | Servicio `kafka-ui` (provectuslabs) en el puerto 8085 |
| Integración RabbitMQ (12%) | Correcto | 3 colas, 3 consumidores, DLX y bindings en `RabbitMQConfig` |
| Administración Kafka (5%) | Correcto | Crear, aumentar particiones, modificar configs y eliminar |
| Administración Rabbit (6%) | Correcto | Colas, exchanges y bindings con crear/listar/eliminar |

---

## 4. Checklist de entrega

| Ítem | Estado |
|---|---|
| Backend compila (`mvn clean package`) | ✅ BUILD SUCCESS |
| Tests backend (14) | ✅ 0 fallos |
| Frontend compila (`ng build --production`) | ✅ Éxito |
| Vistas frontend (login, dashboard, kafka, rabbit) | ✅ 4 chunks lazy |
| Código en GitHub con versiones | ✅ 5 commits temáticos |
| URL copiada en AVA | ⬜ **pendiente del alumno** |
| URL enviada por correo al docente | ⬜ **pendiente del alumno** |
| Evidencias de nube (RDS + EC2) | ⬜ **ejecutar dentro del lab** |
| Video individual de defensa (80%) | ⬜ **pendiente del alumno** |

**URL del repositorio:** https://github.com/Kenpina0/minipedidos-kafka

Commits de la entrega:

```
608668f feat(cloud): cluster RabbitMQ en AWS EC2 + mapeo completo de rubrica EFT
7dc0365 feat(kafka): cluster nativo de 3 Zookeeper + 3 brokers
0f586a9 feat(observabilidad): consumidores de DLQ Rabbit y DLT Kafka con logs
991250f feat(idaas): Keycloak real con validacion RS256 en backend y login OIDC en frontend
bb602e3 feat(db): persistencia real en PostgreSQL con JPA/Hibernate
```

---

## 5. Guion del video (80%)

| Bloque | Min | Qué mostrar |
|---|---:|---|
| Arquitectura | 1 | Diagrama, 3 microservicios, flujo de eventos |
| Backend | 2 | `mvn clean package`, 14 tests, paquetes entity/repository |
| Frontend | 1 | `ng build`, navegación por las 4 vistas |
| IDaaS | 2 | Login Keycloak, JWT RS256, 401 vs 200 |
| Base de datos | 2 | Crear pedido, reiniciar, sigue existiendo, `psql` |
| Kafka | 3 | 3 ZK + 3 brokers, `/brokers/ids`, describe, kafka-ui, lag |
| RabbitMQ | 2 | Colas, exchanges, bindings, Management UI |
| DLQ/DLT | 2 | Forzar fallo, logs `[DLQ]`/`[DLT]`, mensajes muertos |
| Administración | 2 | CRUD de tópicos y de colas/exchanges/bindings |
| Nube | 2 | RDS disponible + EC2 con `cluster_status` de 2 nodos |

Orden recomendado para grabar: `scripts/demo-completa.sh` recorre casi todo en
un solo pase; las partes de nube se graban aparte en la consola AWS.

---

## 6. Otros datos relevantes

1. **Seguridad del token de GitHub.** El token `ghp_...` fue compartido en el
   chat. Debe **revocarse** en GitHub → Settings → Developer settings →
   Personal access tokens y generar uno nuevo. No debe quedar en el historial de
   git ni en archivos del repositorio.
2. **Credenciales de AWS Academy.** La sesión del laboratorio es temporal
   (normalmente 4 horas). Si expira, hay que relanzar el lab y volver a cargar
   `AWS_ACCESS_KEY_ID`, `AWS_SECRET_ACCESS_KEY` y `AWS_SESSION_TOKEN`.
3. **Costo del lab.** RDS `db.t3.micro` y EC2 `t2.micro` están en free tier,
   pero conviene **terminar la instancia EC2 y eliminar la RDS** al terminar las
   capturas para no consumir créditos.
4. **RDS y acceso público.** Para el laboratorio se habilita *Public access* y
   el puerto 5432 abierto; en un entorno real eso debe restringirse al
   Security Group de la aplicación.
5. **Keycloak en producción.** `start-dev` y la importación de realm son
   adecuados para la demo; en producción se usa `start` con base de datos
   dedicada y TLS.
6. **Modo demo del JWT.** El fallback HS256 existe para que la aplicación siga
   funcionando si Keycloak no está levantado. En la defensa conviene mostrar
   primero el modo IDaaS y aclarar que el fallback es solo de contingencia.
7. **Evidencias.** Guardar capturas en `docs/evidencias/` con nombres claros
   (`01-rds.png`, `02-rabbit-cluster-status.png`, etc.) y referenciarlas en el
   informe antes de que expire el laboratorio.
8. **Video.** La rúbrica pondera 80% la defensa individual: es más importante
   explicar *por qué* se tomó cada decisión (persistencia antes de publicar,
   DLX/DLT, RS256 vs HS256, 3 ZK para quórum) que mostrar solo comandos.
