#!/bin/bash
# =============================================================================
#  Inicialización del clúster RabbitMQ de MiniPedidos
#  1) Espera a que ambos nodos estén operativos.
#  2) Une rabbitmq-2 al clúster de rabbitmq-1.
#  3) Declara exchanges (direct + topic), 3 colas de negocio con sus DLQ,
#     bindings y una política de HA.
# =============================================================================
set -euo pipefail

COOKIE="MINIPEDIDOS_CLUSTER_COOKIE_2025"
NODE1="rabbit@rabbitmq-1"
NODE2="rabbit@rabbitmq-2"
API="http://guest:guest@rabbitmq-1:15672/api"

echo "==> Esperando a que rabbitmq-1 responda..."
until rabbitmqctl -n "$NODE1" status >/dev/null 2>&1; do sleep 3; done
echo "==> Esperando a que rabbitmq-2 responda..."
until rabbitmqctl -n "$NODE2" status >/dev/null 2>&1; do sleep 3; done

echo "==> Uniendo $NODE2 al clúster de $NODE1..."
rabbitmqctl -n "$NODE2" stop_app
rabbitmqctl -n "$NODE2" reset
rabbitmqctl -n "$NODE2" join_cluster "$NODE1"
rabbitmqctl -n "$NODE2" start_app

echo "==> Estado del clúster:"
rabbitmqctl -n "$NODE1" cluster_status

# ---------------------------------------------------------------------------
# Declaración de topología vía Management HTTP API (idempotente)
# ---------------------------------------------------------------------------
put() { curl -fsS -u guest:guest -H "content-type: application/json" -X PUT "$API/$1" -d "$2" >/dev/null && echo "   ok -> $1"; }

echo "==> Declarando exchanges..."
put "exchanges/%2F/pedidos.exchange" \
  '{"type":"direct","durable":true,"auto_delete":false,"internal":false,"arguments":{}}'
put "exchanges/%2F/pedidos.topic.exchange" \
  '{"type":"topic","durable":true,"auto_delete":false,"internal":false,"arguments":{}}'
put "exchanges/%2F/pedidos.dlx" \
  '{"type":"direct","durable":true,"auto_delete":false,"internal":false,"arguments":{}}'
put "exchanges/%2F/inventario.dlx" \
  '{"type":"direct","durable":true,"auto_delete":false,"internal":false,"arguments":{}}'
put "exchanges/%2F/notificaciones.dlx" \
  '{"type":"direct","durable":true,"auto_delete":false,"internal":false,"arguments":{}}'

echo "==> Declarando colas de negocio (con DLX)..."
put "queues/%2F/pedidos.cola" \
  '{"durable":true,"arguments":{"x-dead-letter-exchange":"pedidos.dlx","x-dead-letter-routing-key":"pedidos.error"}}'
put "queues/%2F/inventario.cola" \
  '{"durable":true,"arguments":{"x-dead-letter-exchange":"inventario.dlx","x-dead-letter-routing-key":"inventario.error"}}'
put "queues/%2F/notificaciones.cola" \
  '{"durable":true,"arguments":{"x-dead-letter-exchange":"notificaciones.dlx","x-dead-letter-routing-key":"notificacion.error"}}'

echo "==> Declarando colas de mensajes muertos (DLQ)..."
put "queues/%2F/pedidos.dlq"        '{"durable":true,"arguments":{}}'
put "queues/%2F/inventario.dlq"     '{"durable":true,"arguments":{}}'
put "queues/%2F/notificaciones.dlq" '{"durable":true,"arguments":{}}'

echo "==> Declarando bindings..."
put "bindings/%2F/e/pedidos.exchange/q/pedidos.cola" \
  '{"routing_key":"pedidos.nuevo","arguments":{}}'
put "bindings/%2F/e/pedidos.exchange/q/inventario.cola" \
  '{"routing_key":"inventario.reservar","arguments":{}}'
put "bindings/%2F/e/pedidos.exchange/q/notificaciones.cola" \
  '{"routing_key":"notificacion.enviar","arguments":{}}'
# Topic exchange: enrutamiento por patrón
put "bindings/%2F/e/pedidos.topic.exchange/q/pedidos.cola" \
  '{"routing_key":"pedidos.#","arguments":{}}'
put "bindings/%2F/e/pedidos.topic.exchange/q/notificaciones.cola" \
  '{"routing_key":"notificacion.*","arguments":{}}'
# DLX -> DLQ
put "bindings/%2F/e/pedidos.dlx/q/pedidos.dlq" \
  '{"routing_key":"pedidos.error","arguments":{}}'
put "bindings/%2F/e/inventario.dlx/q/inventario.dlq" \
  '{"routing_key":"inventario.error","arguments":{}}'
put "bindings/%2F/e/notificaciones.dlx/q/notificaciones.dlq" \
  '{"routing_key":"notificacion.error","arguments":{}}'

echo "==> Aplicando política de alta disponibilidad (colas replicadas)..."
rabbitmqctl -n "$NODE1" set_policy ha-all "^pedidos\.|^inventario\.|^notificaciones\." \
  '{"ha-mode":"all","ha-sync-mode":"automatic"}' --apply-to queues || true

echo "==> Clúster RabbitMQ inicializado correctamente."
rabbitmqctl -n "$NODE1" list_queues name messages consumers
