#!/usr/bin/env bash
# =====================================================================
# Levanta el clúster Kafka nativo (sin Docker) para la demo EP6:
#   1 Zookeeper (2181) + 3 brokers (9092, 9093, 9094)
# Uso:
#   KAFKA_HOME=/ruta/a/kafka bash scripts/levantar-cluster-local.sh
# Si no defines KAFKA_HOME se asume que los scripts están en el PATH.
# =====================================================================
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
CONF="$ROOT/infra/kafka"
KAFKA_HOME="${KAFKA_HOME:-}"

if [[ -n "$KAFKA_HOME" ]]; then
  ZK_START="$KAFKA_HOME/bin/zookeeper-server-start.sh"
  K_START="$KAFKA_HOME/bin/kafka-server-start.sh"
else
  ZK_START="$(command -v zookeeper-server-start.sh || true)"
  K_START="$(command -v kafka-server-start.sh || true)"
fi

if [[ -z "$ZK_START" || -z "$K_START" ]]; then
  echo "ERROR: no encuentro zookeeper-server-start.sh / kafka-server-start.sh."
  echo "Define KAFKA_HOME, por ejemplo:"
  echo "  KAFKA_HOME=/opt/kafka bash scripts/levantar-cluster-local.sh"
  exit 1
fi

echo "==> 1/3 Zookeeper en 2181"
KAFKA_HEAP_OPTS="-Xms64m -Xmx192m" "$ZK_START" -daemon "$CONF/zookeeper.properties"
sleep 6

echo "==> 2/3 Brokers 1, 2 y 3 (9092, 9093, 9094)"
for i in 1 2 3; do
  KAFKA_HEAP_OPTS="-Xms96m -Xmx224m" "$K_START" -daemon "$CONF/server-$i.properties"
  sleep 2
done
sleep 12

echo "==> 3/3 Esperando a que los 3 brokers estén registrados"
for intento in $(seq 1 20); do
  LISTOS=$("${KAFKA_HOME:+$KAFKA_HOME/bin/}kafka-broker-api-versions.sh" \
            --bootstrap-server localhost:9092 2>/dev/null | grep -c "id:" || true)
  if [[ "$LISTOS" -ge 3 ]]; then
    echo "    OK: $LISTOS brokers activos"
    break
  fi
  sleep 3
done

echo "==> Creando tópicos (3 particiones, factor de réplica 3)"
bash "$ROOT/scripts/crear-topicos-kafka.sh"

echo
echo "Listo. Verifica con:"
echo "  bash scripts/describir-topicos.sh"
