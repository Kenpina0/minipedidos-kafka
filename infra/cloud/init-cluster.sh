#!/usr/bin/env bash
# =============================================================================
# Une rabbit2 al cluster de rabbit1 y deja evidencia en consola.
# Se ejecuta dentro del contenedor efimero "rabbit-cluster-init".
# =============================================================================
set -euo pipefail

echo "==> Esperando a que rabbit1 y rabbit2 respondan..."
for node in rabbit1 rabbit2; do
  for i in $(seq 1 30); do
    if rabbitmqctl -n "rabbit@${node}" -t 10 status >/dev/null 2>&1; then
      echo "    ${node} OK"
      break
    fi
    sleep 2
  done
done

echo "==> Estado del cluster ANTES del join:"
rabbitmqctl -n rabbit@rabbit1 cluster_status || true

echo "==> Uniendo rabbit2 al cluster de rabbit1..."
rabbitmqctl -n rabbit@rabbit2 stop_app || true
rabbitmqctl -n rabbit@rabbit2 join_cluster rabbit@rabbit1 || true
rabbitmqctl -n rabbit@rabbit2 start_app || true

echo "==> Estado del cluster DESPUES del join:"
rabbitmqctl -n rabbit@rabbit1 cluster_status

echo "==> Nodos visibles:"
rabbitmqctl -n rabbit@rabbit1 cluster_status --formatter json || true

echo "==> Listo: cluster RabbitMQ de 2 nodos operativo."
