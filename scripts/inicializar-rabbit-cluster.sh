#!/usr/bin/env bash
# =============================================================================
#  Une los dos nodos RabbitMQ en clúster y declara la topología del proyecto.
#  Pensado para ejecutarse contra el compose de infra/docker-compose-rabbit.yml
#  (el servicio rabbit-cluster-init ya lo hace automáticamente; este script
#   sirve para re-ejecutarlo o para un despliegue manual en cloud).
#
#  Uso: ./scripts/inicializar-rabbit-cluster.sh
# =============================================================================
set -euo pipefail

N1="${N1:-rabbitmq-1}"
N2="${N2:-rabbitmq-2}"
API="http://guest:guest@localhost:15672/api"

echo "==> Uniendo $N2 al clúster de $N1..."
docker exec "$N2" rabbitmqctl stop_app
docker exec "$N2" rabbitmqctl reset
docker exec "$N2" rabbitmqctl join_cluster "rabbit@$N1"
docker exec "$N2" rabbitmqctl start_app

echo "==> Estado del clúster:"
docker exec "$N1" rabbitmqctl cluster_status

put() { curl -fsS -u guest:guest -H "content-type: application/json" -X PUT "$API/$1" -d "$2" >/dev/null && echo "   ok -> $1"; }

echo "==> Exchanges..."
put "exchanges/%2F/pedidos.exchange"       '{"type":"direct","durable":true,"arguments":{}}'
put "exchanges/%2F/pedidos.topic.exchange" '{"type":"topic","durable":true,"arguments":{}}'
put "exchanges/%2F/pedidos.dlx"            '{"type":"direct","durable":true,"arguments":{}}'
put "exchanges/%2F/inventario.dlx"         '{"type":"direct","durable":true,"arguments":{}}'
put "exchanges/%2F/notificaciones.dlx"     '{"type":"direct","durable":true,"arguments":{}}'

echo "==> Colas de negocio con DLX..."
put "queues/%2F/pedidos.cola"        '{"durable":true,"arguments":{"x-dead-letter-exchange":"pedidos.dlx","x-dead-letter-routing-key":"pedidos.error"}}'
put "queues/%2F/inventario.cola"     '{"durable":true,"arguments":{"x-dead-letter-exchange":"inventario.dlx","x-dead-letter-routing-key":"inventario.error"}}'
put "queues/%2F/notificaciones.cola" '{"durable":true,"arguments":{"x-dead-letter-exchange":"notificaciones.dlx","x-dead-letter-routing-key":"notificacion.error"}}'

echo "==> DLQ..."
put "queues/%2F/pedidos.dlq"        '{"durable":true,"arguments":{}}'
put "queues/%2F/inventario.dlq"     '{"durable":true,"arguments":{}}'
put "queues/%2F/notificaciones.dlq" '{"durable":true,"arguments":{}}'

echo "==> Bindings (direct + topic)..."
put "bindings/%2F/e/pedidos.exchange/q/pedidos.cola"        '{"routing_key":"pedidos.nuevo","arguments":{}}'
put "bindings/%2F/e/pedidos.exchange/q/inventario.cola"     '{"routing_key":"inventario.reservar","arguments":{}}'
put "bindings/%2F/e/pedidos.exchange/q/notificaciones.cola" '{"routing_key":"notificacion.enviar","arguments":{}}'
put "bindings/%2F/e/pedidos.topic.exchange/q/pedidos.cola"  '{"routing_key":"pedidos.#","arguments":{}}'
put "bindings/%2F/e/pedidos.topic.exchange/q/notificaciones.cola" '{"routing_key":"notificacion.*","arguments":{}}'
put "bindings/%2F/e/pedidos.dlx/q/pedidos.dlq"              '{"routing_key":"pedidos.error","arguments":{}}'
put "bindings/%2F/e/inventario.dlx/q/inventario.dlq"        '{"routing_key":"inventario.error","arguments":{}}'
put "bindings/%2F/e/notificaciones.dlx/q/notificaciones.dlq" '{"routing_key":"notificacion.error","arguments":{}}'

echo "==> Política HA..."
docker exec "$N1" rabbitmqctl set_policy ha-all "^pedidos\.|^inventario\.|^notificaciones\." \
  '{"ha-mode":"all","ha-sync-mode":"automatic"}' --apply-to queues || true

echo "==> OK. Colas:"
docker exec "$N1" rabbitmqctl list_queues name messages consumers
