# Guía de demostración en vivo — EP6 DSY1107

**Proyecto:** MiniPedidos — Kafka + RabbitMQ cloud native
**Duración objetivo de la demo:** 6 a 8 minutos
**Objetivo de esta guía:** que cualquier integrante del equipo pueda abrir la solución, recorrer cada pantalla y explicar qué está pasando por debajo, sin depender de la memoria. Está pensada para grabarse en una sola toma de pantalla y narrarse encima.

---

## 0. Antes de grabar: checklist de 3 minutos

Ejecuta esto **antes** de apretar "record". Si algo falla, el video se cae.

| # | Verificación | Comando | Resultado esperado |
|---|---|---|---|
| 1 | Zookeeper arriba | `echo ruok \| nc localhost 2181` | `imok` |
| 2 | Los 3 brokers arriba | `for p in 9092 9093 9094; do nc -z localhost $p && echo "$p OK"; done` | tres `OK` |
| 3 | Tópicos con 3 particiones y 3 réplicas | `kafka-topics.sh --bootstrap-server localhost:9092 --describe --topic pedidos-creados` | `Replicas: 1,2,3` y `Isr: 1,2,3` |
| 4 | RabbitMQ arriba | `curl -s -u minipedidos:minipedidos http://localhost:15672/api/overview \| head -c 80` | JSON con `"rabbitmq_version"` |
| 5 | pedidos-service responde | `curl -s localhost:8088/api/pedidos/public/health` | `{"status":"UP"...}` |
| 6 | kafka-admin-service responde | `curl -s localhost:8081/api/kafka/health` | `{"status":"UP"...}` |
| 7 | rabbit-admin-service responde | `curl -s localhost:8082/api/rabbit/health` | `{"status":"UP"...}` |
| 8 | Frontend arriba | abrir `http://localhost:4200` | pantalla de login |

**Orden de arranque si tuviste que reiniciar todo** (respétalo, es la causa #1 de fallos):

```bash
# 1) Zookeeper (siempre primero)
$KAFKA_HOME/bin/zookeeper-server-start.sh -daemon $KAFKA_HOME/config/zookeeper.properties
sleep 5
# 2) Brokers 1, 2 y 3
$KAFKA_HOME/bin/kafka-server-start.sh -daemon infra/kafka/server-1.properties
$KAFKA_HOME/bin/kafka-server-start.sh -daemon infra/kafka/server-2.properties
$KAFKA_HOME/bin/kafka-server-start.sh -daemon infra/kafka/server-3.properties
sleep 12
# 3) Tópicos
bash scripts/crear-topicos-kafka.sh
# 4) RabbitMQ
sudo systemctl start rabbitmq-server   # o: rabbitmq-server -detached
# 5) Microservicios
java -jar pedidos-service/target/pedidos-service-1.0.0.jar &
java -jar kafka-admin-service/target/kafka-admin-service-1.0.0.jar &
java -jar rabbit-admin-service/target/rabbit-admin-service-1.0.0.jar &
# 6) Frontend
cd frontend && npm start
```

> **Si usas Docker en la nube o en tu PC**, en vez de los pasos 1–4 basta con:
> `docker compose -f infra/docker-compose.yml up -d`
> y esperar a que `docker compose ps` muestre todo en `healthy`.

---

## 1. El mapa mental de la demo (dilo primero, 20 segundos)

Antes de mostrar pantallas, di esto. Le da al evaluador el marco para entender todo lo que viene:

> "MiniPedidos recibe pedidos por una API REST protegida con JWT. Cada pedido se publica **simultáneamente en dos sistemas de mensajería con propósitos distintos**: en **Kafka** entra al *log de eventos* para que varios consumidores independientes lo procesen en paralelo y quede el histórico; en **RabbitMQ** entra a *colas de trabajo* con enrutamiento por routing key para inventario y notificaciones, con reintentos y cola de mensajes no entregados. Kafka es el registro duradero y auditable; Rabbit es el reparto de tareas con garantía de entrega y descarte controlado. Los dos conviven en el mismo pedido."

Esa frase es la respuesta directa al criterio "mostrar Kafka y Rabbit conviviendo".

---

## 2. Login y JWT (45 segundos)

**Qué mostrar:** `http://localhost:4200` → pantalla de login.

**Qué decir y hacer:**

1. Muestra los campos vacíos y di: *"El frontend no tiene acceso libre. Toda llamada al backend exige un JWT firmado por el IDaaS."*
2. Escribe usuario `estudiante`, contraseña `minipedidos`, y **antes de hacer clic** abre las DevTools (F12) → pestaña **Network**.
3. Haz clic en *Ingresar*. Señala la petición `POST /api/auth/token` → respuesta `200` con `access_token`.
4. Abre **Application → Local Storage** y muestra la clave `minipedidos.jwt`. Di: *"El token se guarda y un interceptor HTTP lo inyecta como `Authorization: Bearer ...` en cada request posterior."*
5. Recarga la página: sigues dentro. Di: *"La sesión persiste porque el token se revalida en el backend, no solo en el front."*

**Prueba negativa que vale oro (15 segundos, opcional pero muy recomendada):**

```bash
# Sin token -> 401
curl -i -s localhost:8088/api/pedidos | head -1
# Con token -> 200
TOKEN=$(cat /tmp/token.txt)
curl -s -H "Authorization: Bearer $TOKEN" localhost:8088/api/pedidos | head -c 200
```

Di: *"El filtro JWT corre antes del controlador: sin token válido la petición nunca llega a la lógica de negocio."*

---

## 3. Dashboard: el pedido nace y se bifurca (2 minutos)

**Qué mostrar:** la pantalla principal con los KPIs y el formulario.

**Guion:**

1. Señala los KPIs: total de pedidos, pedidos por estado, mensajes en DLT, mensajes en DLQ.
2. Crea un pedido normal: cliente `Ana Torres`, producto `Teclado Mecánico`, cantidad `2` → **Crear pedido**.
3. El pedido aparece de inmediato con estado `PENDIENTE` y un `correlationId` (UUID). Di: *"El correlationId viaja en el evento y en los headers, así puedo seguir el mismo pedido en Kafka, en Rabbit y en los logs."*
4. **Espera 3 segundos.** El dashboard hace polling cada 3 s. El estado cambia a `RESERVADO`. Di: *"Ese cambio no lo hizo el frontend: lo hizo el consumidor de inventario al leer el evento de Kafka y publicar un evento de cambio de estado en el segundo tópico."*
5. Abre una terminal y muestra los logs del servicio:

```bash
tail -n 20 logs/pedidos-service.log
```

Busca y señala las tres líneas clave, en este orden:

- `Rabbit -> pedidos.exchange rk=pedidos.nuevo` (publicación en Rabbit)
- `Kafka -> topic=pedidos-creados partition=N offset=M` (publicación en Kafka, con partición y offset reales)
- `[inventario-group] pedido=... estado=RESERVADO` (consumo)

Di: *"Un solo POST generó un mensaje en cada sistema. Kafka me da partición y offset; Rabbit me da exchange y routing key. Son dos garantías distintas del mismo hecho de negocio."*

**El punto clave que hay que verbalizar:** el `pedidoId` se usa como **key** del mensaje Kafka. Por eso todos los eventos de un mismo pedido caen siempre en la **misma partición**, y por lo tanto se procesan **en orden**. Si no lo dices, el evaluador no lo ve.

---

## 4. Panel Kafka: tópicos, particiones, réplicas, grupos y lag (2,5 minutos)

**Qué mostrar:** menú lateral → **Kafka**.

Esta pantalla es la que más puntos vale. Recórrela en este orden exacto:

### 4.1 Brokers y tópicos

1. Muestra la lista de tópicos: `pedidos-creados`, `pedidos-estado`, `pedidos-creados.DLT`, `pedidos-estado.DLT`.
2. Di: *"Los dos primeros son de negocio, los dos `.DLT` son de descarte. Los cuatro tienen 3 particiones y factor de réplica 3."*
3. Abre `pedidos-creados` y muestra la tabla de particiones: para cada partición, **líder**, **réplicas** y **ISR**.

**Frase obligatoria:** *"Cada partición tiene un líder distinto y dos réplicas sincronizadas. El ISR está completo (3 de 3), lo que significa que puedo perder un broker sin perder datos ni disponibilidad. Con `min.insync.replicas=2` y `acks=all`, una escritura se confirma solo cuando al menos dos réplicas la tienen."*

### 4.2 Justificación del dimensionamiento (te la van a preguntar)

Di esto textualmente, es la respuesta a "justifique 2 tópicos × 3 particiones × 3 réplicas":

> "**Dos tópicos** porque separo *hechos* de *transiciones de estado*: `pedidos-creados` es inmutable, es el evento que ocurrió; `pedidos-estado` es el ciclo de vida del pedido. Consumidores distintos, retención distinta, y si un consumidor de estado se cae no afecta la ingesta.
> **Tres particiones** porque es el paralelismo que necesito: tres consumidores del mismo grupo trabajan en paralelo, uno por partición, y el orden se mantiene por pedido gracias a la key. Tres particiones además calzan con tres brokers, así el liderazgo se reparte uno a uno y no queda un broker ocioso.
> **Tres réplicas** porque con tres brokers la tolerancia es perder uno sin degradar: quedo con 2 de 3, que es exactamente mi `min.insync.replicas`. Con réplica 2 no podría perder un broker sin perder escrituras."

### 4.3 Consumer groups y lag

1. Baja a la sección de **consumer groups**: `inventario-group`, `notificaciones-group`, `auditoria-group`.
2. Abre `inventario-group` y muestra: **3 miembros**, cada uno con **una partición asignada**, y el **lag por partición en 0**.

**Frase obligatoria:** *"Tres miembros, tres particiones, uno a uno. Si levanto un cuarto consumidor queda en espera: no hay partición libre, y eso es correcto, no un error. El lag en 0 significa que el consumidor va al día con el productor; si el lag crece de forma sostenida tengo un consumidor lento o caído, y eso es mi principal señal de alerta operacional."*

3. Si quieres demostrar el reparto en vivo, mata un consumidor y muestra cómo las particiones se reasignan a los dos restantes (rebalanceo). Di: *"Esto es la resiliencia del grupo: el trabajo se redistribuye solo."*

### 4.4 Retención y política de limpieza

Muestra las configuraciones del tópico y di:

> "`retention.ms` en 7 días porque el log es mi fuente de verdad para reprocesar y auditar; pasado ese plazo el pedido ya está cerrado y en la base. `cleanup.policy=delete` porque necesito el histórico completo, no solo el último valor: si fuera un *compactado* perdería los estados intermedios, que es justo lo que audito."

### 4.5 DLT en vivo

1. Vuelve al dashboard y crea un pedido con producto exactamente `ERROR`, cantidad `1`.
2. Vuelve al panel Kafka y muestra que `pedidos-creados.DLT` subió en 1.
3. Di: *"El consumidor validó el payload, lanzó una excepción de negocio, el `DefaultErrorHandler` reintentó dos veces con backoff fijo de un segundo y, agotados los reintentos, publicó el mensaje en la DLT. El mensaje original no se pierde: queda con su payload y su header de excepción para reprocesarlo cuando se corrija."*

---

## 5. Panel Rabbit: colas, exchanges, bindings y DLQ (2 minutos)

**Qué mostrar:** menú lateral → **Rabbit**.

### 5.1 Topología

1. Muestra los **exchanges**: `pedidos.exchange` (direct) y `pedidos.topic.exchange` (topic).
2. Muestra las **colas**: `pedidos.cola`, `inventario.cola`, `notificaciones.cola`, y sus tres `.dlq`.
3. Muestra los **bindings** y explica la diferencia:

> "El exchange **direct** enruta por coincidencia exacta de routing key: `pedidos.nuevo` va a `pedidos.cola`, `inventario.nuevo` a `inventario.cola`, `notificaciones.nuevo` a `notificaciones.cola`. Es reparto de trabajo determinista. El exchange **topic** enruta por patrón: `pedidos.#` captura todo lo que empiece con `pedidos.`, y `notificacion.*` captura un nivel. Eso me permite agregar consumidores nuevos sin tocar al productor."

### 5.2 DLQ en vivo

1. Vuelve al dashboard y crea un pedido con cliente exactamente `ERROR`.
2. Regresa al panel Rabbit: `pedidos.dlq` subió en 1.
3. Di: *"El consumidor lanzó `AmqpRejectAndDontRequeueException`, que le dice a Rabbit que no reencole: el mensaje se rechaza y, por la dead-letter-exchange configurada en la cola, se enruta a `pedidos.dlx` y de ahí a `pedidos.dlq`. Además quedó registrado en el log con el payload completo, que es el requisito de 'logging de mensajes no entregados'."*

### 5.3 Reintentos

Si creas un pedido con cliente `TEMPORAL`, el consumidor falla la primera vez y **sí** se reintenta: verás el contador de reintentos y el mensaje termina procesado. Di: *"Esto demuestra la diferencia entre un error transitorio, que se reintenta con backoff multiplicador 2.0, y un error definitivo, que va derecho a la DLQ."*

### 5.4 El clúster

Di: *"Rabbit corre en dos nodos unidos con `join_cluster` y una política `ha-all` sobre las colas, así que las colas y sus mensajes están replicados en ambos nodos. Si cae el nodo 1, el nodo 2 sigue sirviendo."*

Si tienes acceso a la consola de management, abre `http://localhost:15672` y muestra los dos nodos en **Overview → Nodes**.

---

## 6. Cierre: la convivencia, en una sola frase (30 segundos)

Cierra el video mirando a cámara y di:

> "En resumen: el mismo pedido entra a Kafka como evento inmutable, particionado por pedido, replicado tres veces, consumido por tres grupos independientes que pueden reprocesar el histórico; y entra a Rabbit como tarea de trabajo, enrutada por routing key, con reintentos y descarte controlado. Kafka me da el *qué pasó* y la capacidad de volver atrás; Rabbit me da el *quién lo hace ahora* con garantía de entrega. Los dos con observabilidad: offsets, lag, particiones, colas y DLQ visibles desde el mismo frontend."

---

## 7. Preguntas que probablemente te hagan (y la respuesta corta)

| Pregunta | Respuesta en una línea |
|---|---|
| ¿Por qué no solo Kafka? | Porque Rabbit da enrutamiento flexible por patrón y reintentos por mensaje con DLQ nativa; Kafka da log particionado y replay. Son problemas distintos. |
| ¿Por qué no solo Rabbit? | Porque Rabbit no es un log retenido: una vez consumido y confirmado, el mensaje desaparece. No puedo reprocesar el histórico ni tener varios consumidores independientes leyendo lo mismo. |
| ¿Qué pasa si cae un broker? | El líder de sus particiones se elige entre las réplicas del ISR; con RF 3 y min ISR 2 no hay pérdida ni corte. |
| ¿Qué pasa si el consumidor es más lento que el productor? | El lag crece; es la métrica que monitoreo. Mitigación: más particiones y más instancias en el grupo. |
| ¿Cómo garantizas orden? | Key = `pedidoId`, y Kafka garantiza orden dentro de una partición. |
| ¿Cómo evitas duplicados? | Productor idempotente (`enable.idempotence=true`) y `correlationId` para deduplicar en el consumidor. |
| ¿Dónde está la base de datos? | En esta entrega el almacenamiento es en memoria con un `ConcurrentHashMap`, deliberadamente aislado en `PedidoService` para sustituirlo por la base cloud sin tocar mensajería. |
| ¿El JWT lo emite ustedes? | En la demo el `AuthController` simula el IDaaS con la misma firma HMAC y el mismo `iss`; en producción se cambia solo la URL del emisor. |

---

## 8. Errores típicos en la grabación y cómo evitarlos

1. **Grabar sin haber creado los tópicos.** El servicio arranca igual pero los consumidores no reciben nada porque `auto.create.topics.enable=false`. Verifica el checklist del punto 0.
2. **Mostrar el dashboard sin esperar el polling.** El estado tarda hasta 3 s en pasar a `RESERVADO`. Si no esperas, parece que no funciona.
3. **No abrir las DevTools en el login.** El JWT es criterio de rúbrica; hay que *verlo*.
4. **Hablar de "réplicas" sin mostrar el ISR.** Muestra la tabla de particiones con `Isr: 1,2,3`.
5. **Confundir DLT con DLQ.** Kafka usa `.DLT` (dead letter *topic*); Rabbit usa `.dlq` (dead letter *queue*). Nómbralos bien.
6. **Grabar la terminal con rutas absolutas largas.** Usa `cd` al proyecto primero para que el video se lea.

---

## 9. Estructura sugerida del video (si quieres calzar los 8 minutos)

| Tramo | Contenido | Tiempo |
|---|---|---|
| 0:00 – 0:30 | Portada + mapa mental de la demo | 30 s |
| 0:30 – 1:15 | Login, JWT en DevTools, prueba 401 vs 200 | 45 s |
| 1:15 – 3:15 | Dashboard: crear pedido, ver bifurcación, logs, estado RESERVADO | 2 min |
| 3:15 – 5:45 | Panel Kafka: tópicos, particiones, ISR, grupos, lag, DLT | 2,5 min |
| 5:45 – 7:45 | Panel Rabbit: exchanges, bindings, DLQ, reintentos, clúster | 2 min |
| 7:45 – 8:15 | Cierre: convivencia Kafka + Rabbit | 30 s |

---

## 10. Cómo grabar el video final

1. Reproduce `docs/presentacion/EP6_MiniPedidos_Kafka.mp4` en pantalla completa. Ya trae los subtítulos quemados y la duración exacta (9 min 38 s), así que sirve como **guion visual**.
2. Graba tu voz encima con OBS, QuickTime o la grabadora del móvil, siguiendo los subtítulos.
3. Si prefieres una sola toma de pantalla real (recomendado, vale más), usa la estructura del punto 9 y esta guía como libreto: abre el frontend, recorre las pantallas y habla.
4. Exporta en 1080p, H.264, y revisa que el audio no esté clipping.
5. Sube el video a YouTube (no listado) o Drive y entrega el enlace junto con el PPTX.
