#!/usr/bin/env bash
# =============================================================================
#  Verificación de mensajes muertos (DLQ / DLT) en Kafka y RabbitMQ.
#  Uso: ./scripts/ver-dlq.sh [bootstrap-server]
# =============================================================================
set -euo pipefail
BOOTSTRAP="${1:-localhost:9092}"

echo "==============================================================="
echo " KAFKA - Dead Letter Topics"
echo "==============================================================="
for t in pedidos-creados.DLT pedidos-estado.DLT; do
  echo "--- $t ---"
  timeout 8 kafka-console-consumer.sh --bootstrap-server "$BOOTSTRAP" \
    --topic "$t" --from-beginning --timeout-ms 5000 \
    --property print.key=true --property print.partition=true 2>/dev/null || echo "(sin mensajes)"
  echo
done

echo "==============================================================="
echo " RABBITMQ - Colas de mensajes muertos (Management API)"
echo "==============================================================="
for q in pedidos.dlq inventario.dlq notificaciones.dlq; do
  echo "--- $q ---"
  curl -fsS -u guest:guest "http://localhost:15672/api/queues/%2F/$q" \
    | python3 -c 'import sys,json; d=json.load(sys.stdin); print(f"mensajes={d.get(\"messages\")} consumidores={d.get(\"consumers\")} estado={d.get(\"state\")}")' \
    || echo "(no existe o sin acceso)"
done
