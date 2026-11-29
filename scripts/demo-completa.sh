#!/usr/bin/env bash
# =============================================================================
#  DEMO END-TO-END MiniPedidos (para grabar el video de EP6)
#  Recorre: login JWT -> pedido válido -> pedido inválido (400) ->
#           pedido que fuerza DLQ -> estado de los tópicos -> lag de grupos ->
#           administración Kafka -> administración Rabbit.
#
#  Uso: ./scripts/demo-completa.sh [http://localhost:8080]
# =============================================================================
set -uo pipefail

PEDIDOS="${1:-http://localhost:8080}"
KAFKA_ADMIN="${KAFKA_ADMIN:-http://localhost:8081}"
RABBIT_ADMIN="${RABBIT_ADMIN:-http://localhost:8082}"
USER="${DEMO_USER:-estudiante}"
PASS="${DEMO_PASS:-minipedidos}"

hr() { printf '\n\033[1;36m%s\033[0m\n' "=============================================================="; }
step() { printf '\n\033[1;33m>>> %s\033[0m\n' "$1"; }
pretty() { python3 -m json.tool 2>/dev/null || cat; }

hr; echo " 1) SALUD DE LOS SERVICIOS"
step "pedidos-service"
curl -fsS "$PEDIDOS/api/pedidos/public/health" | pretty
step "kafka-admin-service"
curl -fsS "$KAFKA_ADMIN/api/kafka/health" | pretty
step "rabbit-admin-service"
curl -fsS "$RABBIT_ADMIN/api/rabbit/health" | pretty

hr; echo " 2) LOGIN CONTRA EL IDaaS (emisión de JWT)"
step "POST /api/auth/token"
TOKEN_JSON=$(curl -fsS -X POST "$PEDIDOS/api/auth/token" \
  -H 'Content-Type: application/json' \
  -d "{\"username\":\"$USER\",\"password\":\"$PASS\"}")
echo "$TOKEN_JSON" | pretty
TOKEN=$(echo "$TOKEN_JSON" | python3 -c 'import sys,json;print(json.load(sys.stdin)["access_token"])')

hr; echo " 3) ACCESO SIN TOKEN -> 401"
step "GET /api/pedidos sin Authorization"
curl -s -o /tmp/401.json -w "HTTP %{http_code}\n" "$PEDIDOS/api/pedidos"
cat /tmp/401.json | pretty

hr; echo " 4) PEDIDO VÁLIDO -> 202 y evento a Kafka + Rabbit"
step "POST /api/pedidos (válido)"
curl -fsS -X POST "$PEDIDOS/api/pedidos" \
  -H "Authorization: Bearer $TOKEN" -H 'Content-Type: application/json' \
  -d '{"cliente":"Ana Torres","producto":"Teclado Mecánico","cantidad":2}' | pretty
sleep 3

hr; echo " 5) PEDIDO INVÁLIDO -> 400 (validación de payload)"
step "POST /api/pedidos (cantidad = 0)"
curl -s -o /tmp/400.json -w "HTTP %{http_code}\n" -X POST "$PEDIDOS/api/pedidos" \
  -H "Authorization: Bearer $TOKEN" -H 'Content-Type: application/json' \
  -d '{"cliente":"","producto":"","cantidad":0}'
cat /tmp/400.json | pretty

hr; echo " 6) PEDIDO QUE FUERZA EL DLQ"
step "producto=ERROR -> IllegalArgumentException -> pedidos-creados.DLT"
curl -fsS -X POST "$PEDIDOS/api/pedidos" \
  -H "Authorization: Bearer $TOKEN" -H 'Content-Type: application/json' \
  -d '{"cliente":"Carlos Ruiz","producto":"ERROR","cantidad":1}' | pretty
step "cliente=ERROR -> AmqpRejectAndDontRequeueException -> pedidos.dlq"
curl -fsS -X POST "$PEDIDOS/api/pedidos" \
  -H "Authorization: Bearer $TOKEN" -H 'Content-Type: application/json' \
  -d '{"cliente":"ERROR","producto":"Mouse","cantidad":1}' | pretty
sleep 4

hr; echo " 7) ESTADO DE LOS PEDIDOS EN MEMORIA"
step "GET /api/pedidos"
curl -fsS "$PEDIDOS/api/pedidos" -H "Authorization: Bearer $TOKEN" | pretty

hr; echo " 8) ADMINISTRACIÓN KAFKA (tópicos, particiones, réplicas, ISR)"
step "GET /api/kafka/topics/detalle"
curl -fsS "$KAFKA_ADMIN/api/kafka/topics/detalle" | pretty

hr; echo " 9) CONSUMER GROUPS Y LAG"
step "GET /api/kafka/groups"
curl -fsS "$KAFKA_ADMIN/api/kafka/groups" | pretty
for g in inventario-group auditoria-group notificaciones-group; do
  step "lag de $g"
  curl -fsS "$KAFKA_ADMIN/api/kafka/groups/$g/lag" | pretty
done

hr; echo "10) ADMINISTRACIÓN RABBITMQ (colas, exchanges, bindings)"
step "GET /api/rabbit/overview"
curl -fsS "$RABBIT_ADMIN/api/rabbit/overview" | pretty
step "GET /api/rabbit/queues"
curl -fsS "$RABBIT_ADMIN/api/rabbit/queues" | pretty

hr; echo " DEMO FINALIZADA"
