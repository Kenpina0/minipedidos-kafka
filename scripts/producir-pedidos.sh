#!/usr/bin/env bash
# =============================================================================
#  Productor de prueba: envía N pedidos al tópico 'pedidos-creados'.
#  La clave es el pedidoId, de modo que todos los eventos de un mismo pedido
#  caen SIEMPRE en la misma partición (garantía de orden por clave).
#
#  Uso: ./scripts/producir-pedidos.sh [cantidad] [bootstrap-server]
# =============================================================================
set -euo pipefail
CANTIDAD="${1:-10}"
BOOTSTRAP="${2:-localhost:9092}"
KAFKA_BIN="${KAFKA_BIN:-kafka-console-producer.sh}"

echo "==> Produciendo $CANTIDAD pedidos en pedidos-creados ($BOOTSTRAP)"
for i in $(seq 1 "$CANTIDAD"); do
  id=$((2000 + i))
  ts=$(date -u +"%Y-%m-%dT%H:%M:%SZ")
  echo "${id}:{\"pedidoId\":${id},\"cliente\":\"Cliente ${i}\",\"producto\":\"Producto ${i}\",\"cantidad\":$(( (i % 5) + 1 )),\"estado\":\"PENDIENTE\",\"timestamp\":\"${ts}\",\"correlationId\":\"demo-${id}\",\"version\":1}"
done | "$KAFKA_BIN" --bootstrap-server "$BOOTSTRAP" \
        --topic pedidos-creados \
        --property parse.key=true \
        --property key.separator=:

echo "==> Listo. Verifica consumo con:"
echo "    kafka-console-consumer.sh --bootstrap-server $BOOTSTRAP \\"
echo "      --topic pedidos-creados --from-beginning --property print.key=true"
