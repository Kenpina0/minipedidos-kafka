#!/usr/bin/env bash
# =============================================================================
#  Verificacion de mensajes muertos (DLQ / DLT) en Kafka y RabbitMQ.
#  Complementa la evidencia de logs que emiten DlqRabbitConsumer y
#  KafkaDltConsumer en pedidos-service.
#
#  Uso: ./scripts/ver-dlq.sh [bootstrap-server]
# =============================================================================
set -uo pipefail
BOOTSTRAP="${1:-localhost:9092}"
RABBIT_USER="${RABBIT_USER:-guest}"
RABBIT_PASS="${RABBIT_PASS:-guest}"
RABBIT_API="${RABBIT_API:-http://localhost:15672}"

hr() { printf '\n\033[1;36m%s\033[0m\n' "==============================================================="; }

hr; echo " KAFKA - Dead Letter Topics"
for t in pedidos-creados.DLT pedidos-estado.DLT; do
  echo "--- $t ---"
  timeout 10 kafka-console-consumer.sh --bootstrap-server "$BOOTSTRAP" \
    --topic "$t" --from-beginning --timeout-ms 5000 \
    --property print.key=true --property print.partition=true \
    --property print.headers=true 2>/dev/null || echo "(sin mensajes o cluster no accesible)"
  echo
done

hr; echo " KAFKA - Mensajes DLT vistos por el consumidor de monitoreo"
echo "El grupo dlt-monitor-group consume los DLT y registra cada mensaje con log.error."
echo "Revisa los logs del servicio:"
echo "  docker compose logs pedidos-service | grep '\\[DLT\\]'"

hr; echo " RABBITMQ - Colas de mensajes muertos (Management API)"
for q in pedidos.dlq inventario.dlq notificaciones.dlq; do
  echo "--- $q ---"
  curl -fsS -u "$RABBIT_USER:$RABBIT_PASS" "$RABBIT_API/api/queues/%2F/$q" 2>/dev/null \
    | python3 -c '
import sys, json
d = json.load(sys.stdin)
print(f"  mensajes={d.get(\"messages\")} listos={d.get(\"messages_ready\")} "
      f"no_confirmados={d.get(\"messages_unacknowledged\")} consumidores={d.get(\"consumers\")} estado={d.get(\"state\")}")
' || echo "  (no existe o sin acceso)"
done

hr; echo " RABBITMQ - Cabeceras x-death del ultimo mensaje muerto"
echo "El consumidor DlqRabbitConsumer registra en log.error la cabecera x-death,"
echo "que indica la cola original, el motivo (rejected/expired) y el conteo."
echo "Revisa los logs del servicio:"
echo "  docker compose logs pedidos-service | grep '\\[DLQ\\]'"

hr; echo " Resumen de la evidencia esperada"
cat <<'EOF'
  RabbitMQ:
    - pedidos.queue  -> cliente "ERROR" -> AmqpRejectAndDontRequeueException
                     -> exchange DLX -> pedidos.dlq
    - Log: [DLQ] Mensaje no entregado en cola=pedidos.dlq body=... x-death=[...]
  Kafka:
    - pedidos-creados -> producto "ERROR" -> IllegalArgumentException
                      -> reintentos -> DeadLetterPublishingRecoverer
                      -> pedidos-creados.DLT
    - Log: [DLT] Mensaje no procesable en topico=pedidos-creados.DLT ...
EOF
