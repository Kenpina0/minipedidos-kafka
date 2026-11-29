#!/usr/bin/env bash
# =============================================================================
#  Describe los tópicos, sus particiones, líderes, réplicas e ISR.
#  Uso: ./scripts/describir-topicos.sh [bootstrap-server]
# =============================================================================
set -euo pipefail
BOOTSTRAP="${1:-localhost:9092}"
KAFKA_BIN="${KAFKA_BIN:-kafka-topics.sh}"

for t in pedidos-creados pedidos-estado pedidos-creados.DLT pedidos-estado.DLT; do
  echo "==============================================================="
  echo " TÓPICO: $t"
  echo "==============================================================="
  "$KAFKA_BIN" --bootstrap-server "$BOOTSTRAP" --describe --topic "$t" || true
  echo
done

echo "==============================================================="
echo " CONFIGURACIONES EFECTIVAS (pedidos-creados)"
echo "==============================================================="
kafka-configs.sh --bootstrap-server "$BOOTSTRAP" \
  --entity-type topics --entity-name pedidos-creados --describe || true
