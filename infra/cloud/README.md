# Despliegue en la nube (AWS Academy) - MiniPedidos

Este directorio contiene los artefactos para cumplir los indicadores de rúbrica
que exigen recursos **en la nube**:

| Indicador | Peso | Evidencia que se genera aquí |
|---|---|---|
| Base de datos en la nube | 6% | RDS PostgreSQL (opción A) o PostgreSQL en EC2 (opción B) |
| Clúster RabbitMQ en la nube con docker-compose | 8% | 2 nodos RabbitMQ en EC2 + `rabbitmqctl cluster_status` |

> **Importante:** el entorno del laboratorio AWS Academy es temporal. Ejecuta
> estos pasos dentro de la sesión del lab, toma capturas de pantalla y guárdalas
> en `docs/evidencias/` antes de que expire la sesión.

---

## 0. Requisitos previos

1. Sesión de AWS Academy iniciada y credenciales cargadas en la terminal:

```bash
export AWS_ACCESS_KEY_ID="..."
export AWS_SECRET_ACCESS_KEY="..."
export AWS_SESSION_TOKEN="..."
export AWS_DEFAULT_REGION="us-east-1"
aws sts get-caller-identity   # debe responder con tu cuenta del lab
```

2. Llave SSH `labsuser.pem` con permisos correctos:

```bash
chmod 400 labsuser.pem
```

3. Docker y Docker Compose instalados en la instancia EC2 (el script
   `scripts/desplegar-rabbit-cloud.sh` los instala automáticamente).

---

## 1. Base de datos en la nube (6%)

### Opción A — Amazon RDS PostgreSQL (recomendada)

1. En la consola de AWS Academy abre **RDS → Create database**.
2. Motor **PostgreSQL 16**, plantilla **Free tier**.
3. Configuración:
   - DB instance identifier: `minipedidos-db`
   - Master username: `minipedidos`
   - Master password: `minipedidos123`
   - Instance class: `db.t3.micro`
   - Public access: **Yes** (para el lab)
4. En **Security Group** agrega una regla de entrada TCP **5432** desde
   `0.0.0.0/0` (solo para el laboratorio) o desde la IP de tu EC2.
5. Copia el **endpoint**, por ejemplo:
   `minipedidos-db.abc123xyz.us-east-1.rds.amazonaws.com`

### Opción B — PostgreSQL en EC2 con Docker

```bash
# En la instancia EC2
git clone https://github.com/Kenpina0/minipedidos-kafka.git
cd minipedidos-kafka
docker compose -f infra/docker-compose-db.yml up -d
docker compose -f infra/docker-compose-db.yml ps
```

Esto levanta `minipedidos-db` en el puerto 5432 con volumen persistente.

### Conectar `pedidos-service` a la base en la nube

`pedidos-service` lee la conexión desde variables de entorno (no hay nada
hardcodeado). En el `docker-compose.yml` o en el `.env` de la instancia:

```bash
DB_URL=jdbc:postgresql://<ENDPOINT_RDS_O_IP_EC2>:5432/minipedidos
DB_USER=minipedidos
DB_PASSWORD=minipedidos123
JPA_DDL_AUTO=update
```

Verificación de persistencia real (los datos sobreviven a un reinicio):

```bash
curl -X POST http://localhost:8080/api/pedidos \
  -H 'Content-Type: application/json' \
  -d '{"cliente":"Ana","producto":"Pizza","cantidad":2}'

# Reinicia el servicio y vuelve a consultar: el pedido debe seguir ahí
docker compose restart pedidos-service
curl http://localhost:8080/api/pedidos
```

También puedes comprobarlo directamente en la base:

```bash
psql "host=<ENDPOINT> port=5432 dbname=minipedidos user=minipedidos password=minipedidos123" \
     -c "SELECT pedido_id, cliente, producto, estado FROM pedidos ORDER BY pedido_id;"
```

---

## 2. Clúster RabbitMQ en la nube (8%)

### 2.1 Crear la instancia EC2

En **EC2 → Launch instance**:

- AMI: **Ubuntu Server 22.04 LTS**
- Tipo: `t2.micro` (free tier) o `t3.small` si el lab lo permite
- Key pair: **vockey** / `labsuser`
- Security Group con reglas de entrada:
  - SSH 22 desde tu IP
  - TCP **5672** y **5673** (AMQP de los 2 nodos)
  - TCP **15672** y **15673** (Management UI de los 2 nodos)
- Almacenamiento: 20 GB gp3

### 2.2 Desplegar el clúster

Desde tu máquina local (con `labsuser.pem`):

```bash
export KEY_NAME=labsuser
export SG_ID=sg-xxxxxxxxxxxxxxxxx
export SUBNET_ID=subnet-xxxxxxxxxxxxxxxxx
export AWS_REGION=us-east-1

./scripts/desplegar-rabbit-cloud.sh
```

El script:

1. Crea/verifica el Security Group.
2. Lanza una instancia EC2 Ubuntu con `user-data` que instala Docker.
3. Copia `infra/cloud/` a la instancia por SCP.
4. Ejecuta `docker compose -f docker-compose-rabbit-cloud.yml up -d`.
5. Imprime la IP pública y las URLs de administración.

### 2.3 Verificar el clúster

```bash
ssh -i labsuser.pem ubuntu@<IP_PUBLICA>

cd minipedidos/infra/cloud
docker compose -f docker-compose-rabbit-cloud.yml ps
docker compose -f docker-compose-rabbit-cloud.yml logs rabbit-cluster-init

# Evidencia clave: los DOS nodos deben aparecer en el cluster
docker exec minipedidos-rabbit1-cloud rabbitmqctl cluster_status
```

Salida esperada (extracto):

```
Cluster name: rabbit@rabbit1
Disk Nodes
rabbit@rabbit1
rabbit@rabbit2
Running Nodes
rabbit@rabbit1
rabbit@rabbit2
```

Management UI:

- Nodo 1: `http://<IP_PUBLICA>:15672` (usuario `minipedidos` / `minipedidos`)
- Nodo 2: `http://<IP_PUBLICA>:15673`

En la pestaña **Overview → Nodes** deben verse `rabbit@rabbit1` y
`rabbit@rabbit2`, ambos en estado *running*.

### 2.4 Apuntar `pedidos-service` al RabbitMQ en la nube

```bash
SPRING_RABBITMQ_HOST=<IP_PUBLICA>
SPRING_RABBITMQ_PORT=5672
SPRING_RABBITMQ_USERNAME=minipedidos
SPRING_RABBITMQ_PASSWORD=minipedidos
```

Con eso, los eventos de pedidos viajan a la cola del clúster en EC2 y el
consumidor de `pedidos-service` los procesa (puedes verlo en
`http://<IP_PUBLICA>:15672/#/queues`).

---

## 3. Checklist de evidencias para el video (80%)

- [ ] `aws sts get-caller-identity` mostrando la cuenta del lab.
- [ ] Consola RDS con la instancia `minipedidos-db` en estado **Available**.
- [ ] `psql` o DBeaver mostrando la tabla `pedidos` con filas reales.
- [ ] `curl` de creación de pedido + reinicio del servicio + pedido aún presente.
- [ ] `docker compose ps` del clúster RabbitMQ en EC2.
- [ ] `rabbitmqctl cluster_status` con `rabbit@rabbit1` y `rabbit@rabbit2`.
- [ ] Management UI (puerto 15672) mostrando los 2 nodos.
- [ ] Mensaje publicado y consumido, visible en **Queues → pedidos.queue**.
- [ ] Un mensaje fallido llegando a `pedidos.queue.dlq` (ver `scripts/ver-dlq.sh`).

---

## 4. Limpieza (para no consumir créditos del lab)

```bash
# Terminar la instancia EC2 del clúster
aws ec2 terminate-instances --instance-ids <INSTANCE_ID>

# Eliminar la instancia RDS desde la consola (Delete, sin snapshot final)
```
