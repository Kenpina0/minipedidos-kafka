# Cómo hacer funcionar MiniPedidos de cero

Esta guía explica cómo levantar **todo el sistema** (Kafka + RabbitMQ + los 3 microservicios + el frontend) desde un computador limpio, y cómo comprobar que cada pieza está realmente funcionando. Está escrita para que la sigas en orden, sin saltarte pasos.

---

## 1. Qué necesitas instalado

| Herramienta | Versión mínima | Para qué |
|---|---|---|
| **Docker** + **Docker Compose v2** | Docker 24 / Compose 2.20 | Camino recomendado: levanta todo con un comando |
| **Java JDK** | 17 | Compilar y correr los microservicios |
| **Maven** | 3.9 | Compilar el proyecto multi-módulo |
| **Node.js** | 20 o 22 | Compilar y servir el frontend Angular |
| **Git** | cualquiera | Clonar el repositorio |

Verifica que estén:

```bash
docker --version && docker compose version
java -version && mvn -version
node -v && npm -v
```

Si eliges el **camino sin Docker** (sección 4), además necesitas **Apache Kafka 3.7.x** descargado y **RabbitMQ 3.10+** instalado localmente.

---

## 2. Clonar el proyecto

```bash
git clone https://github.com/Kenpina0/minipedidos-kafka.git
cd minipedidos-kafka
```

Estructura que vas a encontrar:

```
common/                 DTOs y eventos compartidos
pedidos-service/        API REST + JWT + productores/consumidores (puerto 8080 en Docker, 8088 local)
kafka-admin-service/    administración de tópicos, configs, grupos y lag (8081)
rabbit-admin-service/   administración de colas, exchanges y bindings (8082)
frontend/               Angular 18 (puerto 4200 en dev, 80 en Docker)
infra/                  docker-compose y configuraciones
scripts/                scripts de operación
docs/                   documentación y presentación
```

---

## 3. Camino A — Todo con Docker (recomendado, ~5 minutos)

### 3.1 Levantar la infraestructura y los servicios

```bash
docker compose -f infra/docker-compose.yml up -d --build
```

Esto levanta, en este orden:

- **3 Zookeeper** (`2181`, `2182`, `2183`) formando el quórum
- **3 brokers Kafka** (`9092`, `9093`, `9094`) con `default.replication.factor=3` y `min.insync.replicas=2`
- **Kafka-UI** en `http://localhost:8085`
- **2 nodos RabbitMQ** (`5672`/`15672` y `5673`/`15673`) unidos en clúster
- **pedidos-service** en `http://localhost:8080`
- **kafka-admin-service** en `http://localhost:8081`
- **rabbit-admin-service** en `http://localhost:8082`
- **frontend** en `http://localhost:4200`

### 3.2 Esperar a que todo esté sano

```bash
docker compose -f infra/docker-compose.yml ps
```

Espera hasta que los servicios aparezcan en estado `running` o `healthy`. Los brokers tardan entre 30 y 60 segundos en elegir líderes.

### 3.3 Crear los tópicos

Los tópicos **no se crean solos** (`auto.create.topics.enable=false`, a propósito). Hay que crearlos:

```bash
docker compose -f infra/docker-compose.yml exec kafka-1 \
  bash /scripts/crear-topicos-kafka.sh
```

Crea los 4 tópicos, todos con **3 particiones y factor de réplica 3**:

| Tópico | Rol |
|---|---|
| `pedidos-creados` | Evento de negocio: nace un pedido |
| `pedidos-estado` | Transiciones de estado del pedido |
| `pedidos-creados.DLT` | Mensajes que fallaron al procesarse |
| `pedidos-estado.DLT` | Mensajes de estado que fallaron |

### 3.4 Unir el clúster de RabbitMQ y declarar la topología

```bash
docker compose -f infra/docker-compose.yml run --rm rabbit-cluster-init
```

Esto hace `join_cluster` del nodo 2 al nodo 1, declara las **3 colas + 3 DLQ**, los **2 exchanges** (`pedidos.exchange` direct y `pedidos.topic.exchange` topic), los **bindings**, y aplica la política `ha-all` para replicar las colas en ambos nodos.

### 3.5 Abrir la aplicación

Abre **http://localhost:4200** y entra con:

```
usuario:    estudiante
contraseña: minipedidos
```

---

## 4. Camino B — Sin Docker (todo local)

Úsalo si no puedes instalar Docker. Necesitas Kafka 3.7.x y RabbitMQ instalados.

### 4.1 Variables de entorno

```bash
export KAFKA_HOME=/ruta/a/kafka_2.13-3.7.1
```

### 4.2 Levantar Zookeeper y los 3 brokers

El script ya respeta el orden correcto (Zookeeper **siempre** primero):

```bash
bash scripts/levantar-cluster-local.sh
```

Si prefieres hacerlo a mano:

```bash
# 1) Zookeeper
$KAFKA_HOME/bin/zookeeper-server-start.sh -daemon infra/kafka/zookeeper.properties
sleep 6

# 2) Los tres brokers
$KAFKA_HOME/bin/kafka-server-start.sh -daemon infra/kafka/server-1.properties
$KAFKA_HOME/bin/kafka-server-start.sh -daemon infra/kafka/server-2.properties
$KAFKA_HOME/bin/kafka-server-start.sh -daemon infra/kafka/server-3.properties
sleep 12
```

> **Importante:** si arrancas los brokers antes que Zookeeper verás `ConnectException` a `localhost:2181`. No es un bug: es orden de arranque.

### 4.3 Crear los tópicos

```bash
bash scripts/crear-topicos-kafka.sh
bash scripts/describir-topicos.sh      # debe mostrar Replicas: 1,2,3  e  Isr: 1,2,3
```

### 4.4 Levantar RabbitMQ

```bash
sudo systemctl start rabbitmq-server
# o, si no usas systemd:
rabbitmq-server -detached
```

Habilita el plugin de management si no está activo:

```bash
rabbitmq-plugins enable rabbitmq_management
```

### 4.5 Compilar y arrancar los microservicios

```bash
mvn -DskipTests package

java -jar pedidos-service/target/pedidos-service-1.0.0.jar &
java -jar kafka-admin-service/target/kafka-admin-service-1.0.0.jar &
java -jar rabbit-admin-service/target/rabbit-admin-service-1.0.0.jar &
```

Si el puerto `8080` está ocupado, arranca `pedidos-service` con otro puerto:

```bash
SERVER_PORT=8088 java -jar pedidos-service/target/pedidos-service-1.0.0.jar
```

### 4.6 Levantar el frontend

```bash
cd frontend
npm install
npm start
```

Abre **http://localhost:4200**. El archivo `frontend/proxy.conf.json` redirige `/api`, `/kafka-api` y `/rabbit-api` a los tres microservicios, así que no hay que configurar CORS a mano.

---

## 5. Cómo comprobar que TODO funciona (checklist)

Ejecuta esto en orden. Si un paso falla, no sigas: revisa la sección 7.

### 5.1 Los tres brokers están arriba

```bash
for p in 9092 9093 9094; do nc -z localhost $p && echo "$p OK"; done
```

Deben aparecer tres `OK`.

### 5.2 Los tópicos tienen 3 particiones y 3 réplicas

```bash
$KAFKA_HOME/bin/kafka-topics.sh --bootstrap-server localhost:9092 \
  --describe --topic pedidos-creados
```

Busca en cada partición: `Replicas: 1,2,3` e `Isr: 1,2,3`. Si el ISR tiene menos de 3, un broker está caído o no alcanzó a sincronizar.

### 5.3 Los microservicios responden

```bash
curl localhost:8080/api/pedidos/public/health
curl localhost:8081/api/kafka/health
curl localhost:8082/api/rabbit/health
```

Los tres deben devolver `{"estado":"UP", ...}`.

### 5.4 El JWT protege de verdad

```bash
# Sin token -> 401
curl -i localhost:8080/api/pedidos | head -1

# Con token -> 200
TOKEN=$(curl -s -X POST localhost:8080/api/auth/token \
  -H "Content-Type: application/json" \
  -d '{"usuario":"estudiante","clave":"minipedidos"}' \
  | python3 -c "import sys,json;print(json.load(sys.stdin)['access_token'])")
curl -s -H "Authorization: Bearer $TOKEN" localhost:8080/api/pedidos
```

### 5.5 Un pedido se publica en los DOS sistemas

```bash
curl -s -X POST localhost:8080/api/pedidos \
  -H "Authorization: Bearer $TOKEN" -H "Content-Type: application/json" \
  -d '{"cliente":"Ana Torres","producto":"Teclado","cantidad":2}'
```

Luego revisa:

```bash
# Kafka: el offset del tópico subió
$KAFKA_HOME/bin/kafka-get-offsets.sh --bootstrap-server localhost:9092 --topic pedidos-creados

# Rabbit: los mensajes fueron consumidos (0 en cola) y el estado es RESERVADO
curl -s localhost:8082/api/rabbit/queues
```

### 5.6 El flujo reactivo completo

En el dashboard, el pedido debe pasar de `PENDIENTE` a `RESERVADO` en menos de 3 segundos **sin recargar la página**. Eso prueba que el consumidor de inventario leyó el evento de Kafka, actualizó el estado y publicó en `pedidos-estado`.

### 5.7 El DLT de Kafka funciona

```bash
curl -s -X POST localhost:8080/api/pedidos \
  -H "Authorization: Bearer $TOKEN" -H "Content-Type: application/json" \
  -d '{"cliente":"Prueba","producto":"ERROR","cantidad":1}'
```

Espera 5 segundos (hay 2 reintentos con backoff de 1 s) y verifica:

```bash
$KAFKA_HOME/bin/kafka-get-offsets.sh --bootstrap-server localhost:9092 --topic pedidos-creados.DLT
```

El offset debe haber subido. En el dashboard el pedido queda en `RECHAZADO`.

### 5.8 La DLQ de Rabbit funciona

```bash
curl -s -X POST localhost:8080/api/pedidos \
  -H "Authorization: Bearer $TOKEN" -H "Content-Type: application/json" \
  -d '{"cliente":"ERROR","producto":"Mouse","cantidad":1}'
```

```bash
curl -s localhost:8082/api/rabbit/queues | python3 -m json.tool | grep -A2 pedidos.dlq
```

`pedidos.dlq` debe tener al menos 1 mensaje.

### 5.9 Los consumer groups reparten el trabajo

```bash
$KAFKA_HOME/bin/kafka-consumer-groups.sh --bootstrap-server localhost:9092 \
  --describe --group inventario-group
```

Debes ver **3 consumidores** (`CONSUMER-ID` distintos), cada uno con **una partición** asignada y **LAG 0**.

---

## 6. Cómo se ve todo junto (el recorrido de la demo)

1. **Login** → el frontend pide el token a `POST /api/auth/token`, lo guarda y lo adjunta en cada llamada.
2. **Dashboard** → creas un pedido. `POST /api/pedidos` responde `202 Accepted`.
3. **Bifurcación** → `PedidoService` publica el mismo evento en **Kafka** (`pedidos-creados`, key = `pedidoId`) y en **Rabbit** (3 routing keys).
4. **Kafka** → `inventario-group` lee el evento, reserva stock, actualiza el pedido a `RESERVADO` y publica en `pedidos-estado`.
5. **Rabbit** → `pedidos.cola`, `inventario.cola` y `notificaciones.cola` procesan sus copias en paralelo.
6. **Panel Kafka** → ves tópicos, particiones, líder, réplicas, ISR, configuraciones, grupos y lag.
7. **Panel Rabbit** → ves colas, exchanges, bindings y los mensajes en las DLQ.
8. **Errores** → `producto=ERROR` va al DLT de Kafka; `cliente=ERROR` va a la DLQ de Rabbit.

---

## 7. Problemas comunes y cómo resolverlos

| Síntoma | Causa | Solución |
|---|---|---|
| `ConnectException` a `localhost:2181` al arrancar un broker | Zookeeper no estaba listo | Arranca Zookeeper primero y espera 5–6 s |
| Los consumidores no reciben nada | Los tópicos no existen y `auto.create.topics.enable=false` | Ejecuta `scripts/crear-topicos-kafka.sh` |
| `ISR 1/3` o `2/3` | Un broker está caído o sin sincronizar | Revisa los 3 puertos y los logs del broker caído |
| `Port 8080 was already in use` | Otro proceso ocupa el puerto | `SERVER_PORT=8088 java -jar ...` |
| El frontend da 404 en `/api/...` | El proxy no está activo | Usa `npm start` (no `ng serve` a secas) para que tome `proxy.conf.json` |
| `401` en todas las llamadas | Token vencido o ausente | Vuelve a hacer login; el token dura 1 hora |
| `pedidos.dlq` no sube | El consumidor no está escuchando esa cola | Revisa que `rabbit-admin-service` y `pedidos-service` estén arriba |
| RabbitMQ management da `401` | Usuario/clave distintos | Las credenciales de la demo son `minipedidos` / `minipedidos` |
| El clúster Rabbit no se une | Cookie de Erlang distinta entre nodos | Ambos nodos deben compartir `RABBITMQ_ERLANG_COOKIE` |

---

## 8. Apagar todo

```bash
# Docker
docker compose -f infra/docker-compose.yml down -v

# Local
pkill -f pedidos-service
pkill -f kafka-admin-service
pkill -f rabbit-admin-service
$KAFKA_HOME/bin/kafka-server-stop.sh
$KAFKA_HOME/bin/zookeeper-server-stop.sh
```

---

## 9. Credenciales y puertos de referencia

| Componente | Puerto | Credenciales |
|---|---|---|
| Frontend (Docker) | 4200 | — |
| Frontend (dev) | 4200 | — |
| pedidos-service | 8080 (Docker) / 8088 (local) | JWT `estudiante` / `minipedidos` |
| kafka-admin-service | 8081 | — |
| rabbit-admin-service | 8082 | — |
| Kafka-UI | 8085 | — |
| RabbitMQ management | 15672 / 15673 | `minipedidos` / `minipedidos` |
| Brokers Kafka | 9092 / 9093 / 9094 | — |
| Zookeeper | 2181 / 2182 / 2183 | — |
