#!/usr/bin/env bash
# =============================================================================
#  Crea los dos tópicos del proyecto con 3 particiones y factor de réplica 3.
#  Uso:  ./scripts/crear-topicos-kafka.sh [bootstrap-server]
#  Por defecto: localhost:9092 (listener EXTERNAL del docker-compose)
# =============================================================================
set -euo pipefail

BOOTSTRAP="${1:-localhost:9092}"
KAFKA_BIN="${KAFKA_BIN:-kafka-topics.sh}"

crear() {
  local topic="$1"
  echo "==> Creando tópico '$topic' (3 particiones / RF 3)..."
  "$KAFKA_BIN" --bootstrap-server "$BOOTSTRAP" \
    --create --if-not-exists \
    --topic "$topic" \
    --partitions 3 \
    --replication-factor 3 \
    --config retention.ms=604800000 \
    --config cleanup.policy=delete \
    --config min.insync.replicas=2 \
    --config segment.ms=3600000 \
    --config compression.type=snappy
}

crear pedidos-creados
crear pedidos-estado

echo
echo "==> Configuración aplicada:"
for t in pedidos-creados pedidos-estado; do
  echo "--- $t ---"
  "$KAFKA_BIN" --bootstrap-server "$BOOTSTRAP" --describe --topic "$t"
done

echo
echo "==> Tópicos de mensajes muertos (los crea el DeadLetterPublishingRecoverer"
echo "    automáticamente, pero los dejamos explícitos para la demo):"
for t in pedidos-creados.DLT pedidos-estado.DLT; do
  "$KAFKA_BIN" --bootstrap-server "$BOOTSTRAP" \
    --create --if-not-exists --topic "$t" \
    --partitions 3 --replication-factor 3 \
    --config retention.ms=1209600000 --config cleanup.policy=delete
done

echo
echo "==> Listado final:"
"$KAFKA_BIN" --bootstrap-server "$BOOTSTRAP" --list
