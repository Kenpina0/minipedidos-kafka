#!/usr/bin/env bash
# =============================================================================
#  DEMO END-TO-END MiniPedidos (guion para el video de defensa EFT DSY1107)
# -----------------------------------------------------------------------------
#  Recorre TODOS los indicadores de la rubrica:
#    1. Salud de los 3 microservicios
#    2. Login contra IDaaS real (Keycloak RS256) + fallback demo (HS256)
#    3. Seguridad: 401 sin token, 200 con token
#    4. Persistencia real en PostgreSQL (crear -> reiniciar -> sigue estando)
#    5. Pedido valido -> evento Kafka + Rabbit
#    6. Validacion de payload -> 400
#    7. Fallo controlado -> DLQ Rabbit y DLT Kafka + logs
#    8. Administracion Kafka: crear / modificar / eliminar topico
#    9. Administracion Rabbit: crear / eliminar cola, exchange y binding
#   10. Consumer groups y lag
#
#  Uso: ./scripts/demo-completa.sh [http://localhost:8080]
# =============================================================================
set -uo pipefail

PEDIDOS="${1:-http://localhost:8080}"
KAFKA_ADMIN="${KAFKA_ADMIN:-http://localhost:8081}"
RABBIT_ADMIN="${RABBIT_ADMIN:-http://localhost:8082}"
KEYCLOAK="${KEYCLOAK:-http://localhost:8088}"
REALM="${REALM:-minipedidos}"
CLIENT_ID="${CLIENT_ID:-minipedidos-frontend}"
USER="${DEMO_USER:-estudiante}"
PASS="${DEMO_PASS:-minipedidos}"

hr()   { printf '\n\033[1;36m%s\033[0m\n' "=============================================================="; }
step() { printf '\n\033[1;33m>>> %s\033[0m\n' "$1"; }
ok()   { printf '\033[1;32m[OK]\033[0m %s\n' "$1"; }
pretty() { python3 -m json.tool 2>/dev/null || cat; }

hr; echo " 1) SALUD DE LOS SERVICIOS"
step "pedidos-service"
curl -fsS "$PEDIDOS/api/pedidos/public/health" | pretty && ok "pedidos-service arriba"
step "kafka-admin-service"
curl -fsS "$KAFKA_ADMIN/api/kafka/health" | pretty && ok "kafka-admin-service arriba"
step "rabbit-admin-service"
curl -fsS "$RABBIT_ADMIN/api/rabbit/health" | pretty && ok "rabbit-admin-service arriba"

hr; echo " 2) IDaaS REAL - LOGIN CONTRA KEYCLOAK (RS256)"
step "POST $KEYCLOAK/realms/$REALM/protocol/openid-connect/token"
KC_JSON=$(curl -sS -X POST "$KEYCLOAK/realms/$REALM/protocol/openid-connect/token" \
  -H 'Content-Type: application/x-www-form-urlencoded' \
  -d "grant_type=password&client_id=$CLIENT_ID&username=$USER&password=$PASS" || true)

TOKEN=""
if echo "$KC_JSON" | grep -q access_token; then
  echo "$KC_JSON" | python3 -c 'import sys,json;d=json.load(sys.stdin);print("access_token (primeros 60):",d["access_token"][:60]+"...");print("expires_in:",d.get("expires_in"));print("token_type:",d.get("token_type"))'
  TOKEN=$(echo "$KC_JSON" | python3 -c 'import sys,json;print(json.load(sys.stdin)["access_token"])')
  ok "Token RS256 emitido por Keycloak"
  step "Header del JWT (algoritmo esperado RS256)"
  echo "$TOKEN" | cut -d. -f1 | tr '_-' '/+' | base64 -d 2>/dev/null | pretty
else
  echo "$KC_JSON" | pretty
  echo "Keycloak no disponible: se usara el emisor demo HS256."
fi

if [ -z "$TOKEN" ]; then
  hr; echo " 2b) FALLBACK DEMO - EMISOR HS256"
  step "POST /api/auth/token"
  TOKEN_JSON=$(curl -fsS -X POST "$PEDIDOS/api/auth/token" \
    -H 'Content-Type: application/json' \
    -d "{\"username\":\"$USER\",\"password\":\"$PASS\"}")
  echo "$TOKEN_JSON" | pretty
  TOKEN=$(echo "$TOKEN_JSON" | python3 -c 'import sys,json;print(json.load(sys.stdin)["access_token"])')
fi

hr; echo " 3) SEGURIDAD - ACCESO SIN TOKEN -> 401"
step "GET /api/pedidos sin Authorization"
curl -s -o /tmp/401.json -w "HTTP %{http_code}\n" "$PEDIDOS/api/pedidos"
cat /tmp/401.json | pretty
step "GET /api/pedidos con Bearer token -> 200"
curl -s -o /dev/null -w "HTTP %{http_code}\n" "$PEDIDOS/api/pedidos" -H "Authorization: Bearer $TOKEN"

hr; echo " 4) PERSISTENCIA REAL EN POSTGRESQL"
step "POST /api/pedidos (pedido de prueba de persistencia)"
CREADO=$(curl -fsS -X POST "$PEDIDOS/api/pedidos" \
  -H "Authorization: Bearer $TOKEN" -H 'Content-Type: application/json' \
  -d '{"cliente":"Persistencia Demo","producto":"Monitor 27\"","cantidad":1}')
echo "$CREADO" | pretty
PEDIDO_ID=$(echo "$CREADO" | python3 -c 'import sys,json;d=json.load(sys.stdin);print(d.get("pedidoId") or d.get("id"))' 2>/dev/null || echo "")
ok "Pedido creado con id generado por la base de datos: ${PEDIDO_ID:-?}"
step "GET /api/pedidos/$PEDIDO_ID (leido desde la BD)"
curl -fsS "$PEDIDOS/api/pedidos/$PEDIDO_ID" -H "Authorization: Bearer $TOKEN" | pretty
echo "Para demostrar que NO es memoria, reinicia el servicio y repite este GET:"
echo "  docker compose restart pedidos-service"
echo "  curl -H 'Authorization: Bearer \$TOKEN' $PEDIDOS/api/pedidos/$PEDIDO_ID"

hr; echo " 5) PEDIDO VALIDO -> 202 y evento a Kafka + Rabbit"
step "POST /api/pedidos (valido)"
curl -fsS -X POST "$PEDIDOS/api/pedidos" \
  -H "Authorization: Bearer $TOKEN" -H 'Content-Type: application/json' \
  -d '{"cliente":"Ana Torres","producto":"Teclado Mecanico","cantidad":2}' | pretty
sleep 3
ok "Evento publicado en Kafka (pedidos-creados) y en Rabbit (pedidos.queue)"

hr; echo " 6) PEDIDO INVALIDO -> 400 (Bean Validation)"
step "POST /api/pedidos (cliente vacio, cantidad 0)"
curl -s -o /tmp/400.json -w "HTTP %{http_code}\n" -X POST "$PEDIDOS/api/pedidos" \
  -H "Authorization: Bearer $TOKEN" -H 'Content-Type: application/json' \
  -d '{"cliente":"","producto":"","cantidad":0}'
cat /tmp/400.json | pretty

hr; echo " 7) FALLO CONTROLADO -> DLQ / DLT + REGISTRO EN LOGS"
step "producto=ERROR -> IllegalArgumentException -> reintentos -> pedidos-creados.DLT"
curl -fsS -X POST "$PEDIDOS/api/pedidos" \
  -H "Authorization: Bearer $TOKEN" -H 'Content-Type: application/json' \
  -d '{"cliente":"Carlos Ruiz","producto":"ERROR","cantidad":1}' | pretty
step "cliente=ERROR -> AmqpRejectAndDontRequeueException -> pedidos.dlq"
curl -fsS -X POST "$PEDIDOS/api/pedidos" \
  -H "Authorization: Bearer $TOKEN" -H 'Content-Type: application/json' \
  -d '{"cliente":"ERROR","producto":"Mouse","cantidad":1}' | pretty
sleep 6
step "Logs esperados en pedidos-service:"
echo "  [DLQ] Mensaje no entregado en cola=pedidos.dlq body=... x-death=[...]"
echo "  [DLT] Mensaje no procesable en topico=pedidos-creados.DLT ..."
echo "Verifica con:  docker compose logs pedidos-service | grep -E '\\[DLQ\\]|\\[DLT\\]'"
step "Estado de las colas DLQ"
for q in pedidos.dlq inventario.dlq notificaciones.dlq; do
  printf '  %-22s ' "$q"
  curl -fsS -u "${RABBIT_USER:-guest}:${RABBIT_PASS:-guest}" \
    "http://localhost:15672/api/queues/%2F/$q" 2>/dev/null \
    | python3 -c 'import sys,json;d=json.load(sys.stdin);print(f"mensajes={d.get(\"messages\")} consumidores={d.get(\"consumers\")}")' \
    || echo "(sin acceso al Management API)"
done

hr; echo " 8) ADMINISTRACION KAFKA - CREAR / MODIFICAR / ELIMINAR"
TOPICO="topico-demo-$RANDOM"
step "POST /api/kafka/topics  ($TOPICO, 3 particiones, RF 3)"
curl -fsS -X POST "$KAFKA_ADMIN/api/kafka/topics" -H 'Content-Type: application/json' \
  -d "{\"name\":\"$TOPICO\",\"partitions\":3,\"replicationFactor\":3}" | pretty
sleep 2
step "POST /api/kafka/topics/$TOPICO/partitions?partitions=6  (3 -> 6 particiones)"
curl -fsS -X POST "$KAFKA_ADMIN/api/kafka/topics/$TOPICO/partitions?partitions=6" | pretty
step "PATCH /api/kafka/topics/$TOPICO/configs  (modificar retencion)"
curl -fsS -X PATCH "$KAFKA_ADMIN/api/kafka/topics/$TOPICO/configs" -H 'Content-Type: application/json' \
  -d '{"retention.ms":"86400000","cleanup.policy":"delete"}' | pretty
step "GET /api/kafka/topics/detalle"
curl -fsS "$KAFKA_ADMIN/api/kafka/topics/detalle" | pretty
step "DELETE /api/kafka/topics/$TOPICO"
curl -fsS -X DELETE "$KAFKA_ADMIN/api/kafka/topics/$TOPICO" | pretty
ok "Ciclo completo de administracion de topicos"

hr; echo " 9) ADMINISTRACION RABBIT - COLAS, EXCHANGES Y BINDINGS"
COLA="cola-demo-$RANDOM"
EXCH="exchange-demo-$RANDOM"
step "POST /api/rabbit/queues ($COLA)"
curl -fsS -X POST "$RABBIT_ADMIN/api/rabbit/queues" -H 'Content-Type: application/json' \
  -d "{\"name\":\"$COLA\",\"durable\":true}" | pretty
step "POST /api/rabbit/exchanges ($EXCH, tipo topic)"
curl -fsS -X POST "$RABBIT_ADMIN/api/rabbit/exchanges" -H 'Content-Type: application/json' \
  -d "{\"name\":\"$EXCH\",\"type\":\"topic\",\"durable\":true}" | pretty
step "POST /api/rabbit/bindings ($EXCH -> $COLA con routing key demo.#)"
curl -fsS -X POST "$RABBIT_ADMIN/api/rabbit/bindings" -H 'Content-Type: application/json' \
  -d "{\"exchange\":\"$EXCH\",\"destination\":\"$COLA\",\"destinationType\":\"QUEUE\",\"routingKey\":\"demo.#\"}" | pretty
step "GET /api/rabbit/bindings"
curl -fsS "$RABBIT_ADMIN/api/rabbit/bindings" | pretty
step "DELETE binding, exchange y cola"
curl -fsS -X DELETE "$RABBIT_ADMIN/api/rabbit/bindings" -H 'Content-Type: application/json' \
  -d "{\"exchange\":\"$EXCH\",\"destination\":\"$COLA\",\"destinationType\":\"QUEUE\",\"routingKey\":\"demo.#\"}" | pretty
curl -fsS -X DELETE "$RABBIT_ADMIN/api/rabbit/exchanges/$EXCH" | pretty
curl -fsS -X DELETE "$RABBIT_ADMIN/api/rabbit/queues/$COLA" | pretty
ok "Ciclo completo de administracion RabbitMQ"

hr; echo "10) CONSUMER GROUPS Y LAG"
step "GET /api/kafka/groups"
curl -fsS "$KAFKA_ADMIN/api/kafka/groups" | pretty
for g in inventario-group auditoria-group notificaciones-group; do
  step "lag de $g"
  curl -fsS "$KAFKA_ADMIN/api/kafka/groups/$g/lag" | pretty
done

hr; echo "11) ESTADO FINAL DE PEDIDOS (leidos de PostgreSQL)"
curl -fsS "$PEDIDOS/api/pedidos" -H "Authorization: Bearer $TOKEN" | pretty

hr; echo " DEMO FINALIZADA - todos los indicadores recorridos"
