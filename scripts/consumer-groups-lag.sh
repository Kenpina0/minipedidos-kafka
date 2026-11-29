#!/usr/bin/env bash
# =============================================================================
#  Inspección de consumer groups y cálculo de LAG por partición.
#  Uso: ./scripts/consumer-groups-lag.sh [bootstrap-server]
# =============================================================================
set -euo pipefail
BOOTSTRAP="${1:-localhost:9092}"

echo "==============================================================="
echo " CONSUMER GROUPS"
echo "==============================================================="
kafka-consumer-groups.sh --bootstrap-server "$BOOTSTRAP" --list

for g in inventario-group auditoria-group notificaciones-group; do
  echo
  echo "==============================================================="
  echo " GRUPO: $g  (offsets, lag y distribución por partición)"
  echo "==============================================================="
  kafka-consumer-groups.sh --bootstrap-server "$BOOTSTRAP" \
    --describe --group "$g" --members --verbose || true
done
