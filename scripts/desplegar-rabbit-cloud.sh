#!/usr/bin/env bash
# =============================================================================
# MiniPedidos - Despliegue del cluster RabbitMQ en AWS EC2
# -----------------------------------------------------------------------------
# Crea (si no existe) un Security Group, lanza una instancia Ubuntu con Docker,
# copia infra/cloud y levanta el cluster de 2 nodos con docker-compose.
#
# Variables de entorno:
#   AWS_REGION   (default us-east-1)
#   KEY_NAME     (default labsuser)
#   SG_ID        (opcional: si no se indica, se crea uno nuevo)
#   SUBNET_ID    (opcional: si no se indica, se usa la default del VPC)
#   INSTANCE_TYPE(default t2.micro)
#   SSH_KEY_PATH (default ./labsuser.pem)
#
# Requisitos: awscli v2, ssh, scp, tar
# =============================================================================
set -euo pipefail

AWS_REGION="${AWS_REGION:-us-east-1}"
KEY_NAME="${KEY_NAME:-labsuser}"
INSTANCE_TYPE="${INSTANCE_TYPE:-t2.micro}"
SSH_KEY_PATH="${SSH_KEY_PATH:-./labsuser.pem}"
PROJECT_TAG="minipedidos-rabbit-cloud"
ROOT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"

log()  { printf '\033[1;34m[%s]\033[0m %s\n' "$(date +%H:%M:%S)" "$*"; }
fail() { printf '\033[1;31m[ERROR]\033[0m %s\n' "$*" >&2; exit 1; }

command -v aws >/dev/null || fail "awscli no esta instalado"
[ -f "$SSH_KEY_PATH" ] || fail "No se encontro la llave SSH: $SSH_KEY_PATH"

log "Verificando credenciales AWS..."
aws sts get-caller-identity >/dev/null || fail "Credenciales AWS invalidas o expiradas"

# -----------------------------------------------------------------------------
# 1. Security Group
# -----------------------------------------------------------------------------
if [ -z "${SG_ID:-}" ]; then
  log "Buscando Security Group existente ($PROJECT_TAG)..."
  SG_ID="$(aws ec2 describe-security-groups \
      --region "$AWS_REGION" \
      --filters "Name=tag:Name,Values=$PROJECT_TAG" \
      --query 'SecurityGroups[0].GroupId' --output text 2>/dev/null || echo None)"

  if [ "$SG_ID" = "None" ] || [ -z "$SG_ID" ]; then
    log "Creando Security Group $PROJECT_TAG..."
    SG_ID="$(aws ec2 create-security-group \
        --region "$AWS_REGION" \
        --group-name "$PROJECT_TAG" \
        --description "MiniPedidos RabbitMQ cluster (AMQP + Management UI)" \
        --query 'GroupId' --output text)"
    aws ec2 create-tags --region "$AWS_REGION" --resources "$SG_ID" \
        --tags "Key=Name,Value=$PROJECT_TAG"

    log "Abriendo puertos 22, 5672, 5673, 15672, 15673..."
    for port in 22 5672 5673 15672 15673; do
      aws ec2 authorize-security-group-ingress --region "$AWS_REGION" \
          --group-id "$SG_ID" --protocol tcp --port "$port" --cidr 0.0.0.0/0 >/dev/null
    done
  else
    log "Reutilizando Security Group: $SG_ID"
  fi
fi

# -----------------------------------------------------------------------------
# 2. Subnet (default si no se indica)
# -----------------------------------------------------------------------------
if [ -z "${SUBNET_ID:-}" ]; then
  log "Obteniendo subnet default..."
  SUBNET_ID="$(aws ec2 describe-subnets --region "$AWS_REGION" \
      --filters "Name=default-for-az,Values=true" \
      --query 'Subnets[0].SubnetId' --output text)"
fi
log "Subnet: $SUBNET_ID"

# -----------------------------------------------------------------------------
# 3. AMI Ubuntu 22.04 (Canonical, via SSM parameter)
# -----------------------------------------------------------------------------
log "Resolviendo AMI Ubuntu 22.04..."
AMI_ID="$(aws ssm get-parameters --region "$AWS_REGION" \
    --names /aws/service/canonical/ubuntu/server/22.04/stable/current/amd64/hvm/ebs-gp2/ami-id \
    --query 'Parameters[0].Value' --output text)"
log "AMI: $AMI_ID"

# -----------------------------------------------------------------------------
# 4. user-data: instala Docker + compose plugin
# -----------------------------------------------------------------------------
USER_DATA_FILE="$(mktemp)"
cat > "$USER_DATA_FILE" <<'EOF'
#!/bin/bash
set -eux
apt-get update -y
apt-get install -y ca-certificates curl gnupg git
install -m 0755 -d /etc/apt/keyrings
curl -fsSL https://download.docker.com/linux/ubuntu/gpg | gpg --dearmor -o /etc/apt/keyrings/docker.gpg
chmod a+r /etc/apt/keyrings/docker.gpg
echo "deb [arch=$(dpkg --print-architecture) signed-by=/etc/apt/keyrings/docker.gpg] https://download.docker.com/linux/ubuntu $(. /etc/os-release && echo $VERSION_CODENAME) stable" \
  > /etc/apt/sources.list.d/docker.list
apt-get update -y
apt-get install -y docker-ce docker-ce-cli containerd.io docker-compose-plugin
usermod -aG docker ubuntu
systemctl enable --now docker
EOF

# -----------------------------------------------------------------------------
# 5. Lanzar instancia
# -----------------------------------------------------------------------------
log "Lanzando instancia EC2 ($INSTANCE_TYPE)..."
INSTANCE_ID="$(aws ec2 run-instances --region "$AWS_REGION" \
    --image-id "$AMI_ID" \
    --instance-type "$INSTANCE_TYPE" \
    --key-name "$KEY_NAME" \
    --security-group-ids "$SG_ID" \
    --subnet-id "$SUBNET_ID" \
    --associate-public-ip-address \
    --user-data "file://$USER_DATA_FILE" \
    --tag-specifications "ResourceType=instance,Tags=[{Key=Name,Value=$PROJECT_TAG}]" \
    --query 'Instances[0].InstanceId' --output text)"
rm -f "$USER_DATA_FILE"
log "Instancia: $INSTANCE_ID"

log "Esperando estado running..."
aws ec2 wait instance-running --region "$AWS_REGION" --instance-ids "$INSTANCE_ID"

PUBLIC_IP="$(aws ec2 describe-instances --region "$AWS_REGION" \
    --instance-ids "$INSTANCE_ID" \
    --query 'Reservations[0].Instances[0].PublicIpAddress' --output text)"
log "IP publica: $PUBLIC_IP"

log "Esperando a que SSH y cloud-init terminen (90s)..."
sleep 90

SSH_OPTS=(-i "$SSH_KEY_PATH" -o StrictHostKeyChecking=no -o UserKnownHostsFile=/dev/null)

# -----------------------------------------------------------------------------
# 6. Copiar infra/cloud y levantar el cluster
# -----------------------------------------------------------------------------
log "Empaquetando infra/cloud..."
TARBALL="$(mktemp --suffix=.tar.gz)"
tar -czf "$TARBALL" -C "$ROOT_DIR/infra" cloud

log "Copiando a la instancia..."
for i in $(seq 1 10); do
  if scp "${SSH_OPTS[@]}" "$TARBALL" "ubuntu@$PUBLIC_IP:/home/ubuntu/cloud.tar.gz"; then break; fi
  log "SCP fallo, reintentando en 15s ($i/10)..."; sleep 15
done
rm -f "$TARBALL"

log "Levantando cluster RabbitMQ..."
ssh "${SSH_OPTS[@]}" "ubuntu@$PUBLIC_IP" 'bash -s' <<'REMOTE'
set -eux
mkdir -p ~/minipedidos/infra
tar -xzf ~/cloud.tar.gz -C ~/minipedidos/infra
cd ~/minipedidos/infra/cloud
chmod +x init-cluster.sh
sudo docker compose -f docker-compose-rabbit-cloud.yml up -d
sleep 45
sudo docker compose -f docker-compose-rabbit-cloud.yml logs rabbit-cluster-init || true
echo "=================== CLUSTER STATUS ==================="
sudo docker exec minipedidos-rabbit1-cloud rabbitmqctl cluster_status
REMOTE

cat <<EOF

=============================================================================
 CLUSTER RABBITMQ DESPLEGADO EN AWS
-----------------------------------------------------------------------------
 Instancia EC2 : $INSTANCE_ID
 IP publica    : $PUBLIC_IP

 Management UI :
   Nodo 1 -> http://$PUBLIC_IP:15672   (minipedidos / minipedidos)
   Nodo 2 -> http://$PUBLIC_IP:15673   (minipedidos / minipedidos)

 AMQP :
   Nodo 1 -> amqp://minipedidos:minipedidos@$PUBLIC_IP:5672
   Nodo 2 -> amqp://minipedidos:minipedidos@$PUBLIC_IP:5673

 SSH :
   ssh -i $SSH_KEY_PATH ubuntu@$PUBLIC_IP

 Variables para pedidos-service :
   SPRING_RABBITMQ_HOST=$PUBLIC_IP
   SPRING_RABBITMQ_PORT=5672
   SPRING_RABBITMQ_USERNAME=minipedidos
   SPRING_RABBITMQ_PASSWORD=minipedidos

 Para terminar la instancia :
   aws ec2 terminate-instances --region $AWS_REGION --instance-ids $INSTANCE_ID
=============================================================================
EOF
