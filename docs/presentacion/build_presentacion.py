#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""
Generador de la presentacion EP6 (DSY1107) para MiniPedidos.

Produce:
  - slides/slide-XX.png    (1920x1080, diseno propio)
  - EP6_MiniPedidos_Kafka.pptx (una imagen por slide + notas del orador)
  - EP6_subtitulos.srt     (subtitulos para el video)
  - duraciones.json        (segundos por slide, usado por el video)
"""
import json
import os
from PIL import Image, ImageDraw, ImageFont

BASE = os.path.dirname(os.path.abspath(__file__))
SHOTS = os.path.abspath(os.path.join(BASE, "..", "..", "..", "..", "shots"))
OUT = os.path.join(BASE, "slides")
os.makedirs(OUT, exist_ok=True)

W, H = 1920, 1080
BG = (11, 17, 32)
PANEL = (19, 28, 49)
PANEL2 = (24, 35, 60)
PRIMARY = (56, 189, 248)
ORANGE = (251, 146, 60)
GREEN = (52, 211, 153)
RED = (248, 113, 113)
YELLOW = (250, 204, 21)
TEXT = (226, 232, 240)
MUTED = (148, 163, 184)
LINE = (45, 60, 90)

F = "/usr/share/fonts/truetype/dejavu/"
def font(size, bold=False, mono=False):
    if mono:
        return ImageFont.truetype(F + "DejaVuSansMono.ttf", size)
    return ImageFont.truetype(F + ("DejaVuSans-Bold.ttf" if bold else "DejaVuSans.ttf"), size)


def tw(d, text, f):
    b = d.textbbox((0, 0), text, font=f)
    return b[2] - b[0]


def wrap(text, f, maxw, d):
    words, lines, cur = text.split(), [], ""
    for w_ in words:
        probe = (cur + " " + w_).strip()
        if tw(d, probe, f) <= maxw:
            cur = probe
        else:
            if cur:
                lines.append(cur)
            cur = w_
    if cur:
        lines.append(cur)
    return lines


def canvas():
    img = Image.new("RGB", (W, H), BG)
    d = ImageDraw.Draw(img)
    # barra superior y detalles
    d.rectangle([0, 0, W, 6], fill=PRIMARY)
    d.rectangle([0, 6, W // 3, 6], fill=ORANGE)
    # grilla tenue
    for x in range(0, W, 80):
        d.line([(x, 0), (x, H)], fill=(15, 23, 42))
    for y in range(0, H, 80):
        d.line([(0, y), (W, y)], fill=(15, 23, 42))
    return img, d


def header(d, tag, title, subtitle=None, color=PRIMARY):
    d.text((90, 58), "MINIPEDIDOS", font=font(24, True), fill=color)
    d.text((90 + tw(d, "MINIPEDIDOS", font(24, True)) + 18, 58), "·  DSY1107  ·  EP6",
           font=font(24), fill=MUTED)
    size = 58
    while tw(d, title, font(size, True)) > W - 180 and size > 36:
        size -= 2
    d.text((90, 108), title, font=font(size, True), fill=TEXT)
    y = 190
    if subtitle:
        for ln in wrap(subtitle, font(30), W - 200, d):
            d.text((90, y), ln, font=font(30), fill=MUTED)
            y += 42
    d.line([(90, y + 14), (W - 90, y + 14)], fill=LINE, width=2)
    return y + 44


def footer(d, idx, total, label="Kafka + RabbitMQ en arquitectura cloud native"):
    d.line([(90, H - 62), (W - 90, H - 62)], fill=LINE, width=1)
    d.text((90, H - 50), label, font=font(20), fill=MUTED)
    d.text((W - 150, H - 50), f"{idx:02d} / {total:02d}", font=font(20, True), fill=PRIMARY)


def bullets(d, items, x, y, w, size=31, gap=22, color=PRIMARY, marker="▸"):
    f = font(size)
    fb = font(size, True)
    for it in items:
        bold_part, rest = (it if isinstance(it, tuple) else (None, it))
        # marcador
        d.text((x, y + 2), marker, font=font(size - 2, True), fill=color)
        tx = x + 34
        if bold_part:
            d.text((tx, y), bold_part, font=fb, fill=TEXT)
            off = tw(d, bold_part + " ", fb)
            lines = wrap(rest, f, w - 34 - off, d)
            if lines:
                d.text((tx + off, y), lines[0], font=f, fill=MUTED)
                for ln in lines[1:]:
                    y += size + 10
                    d.text((tx, y), ln, font=f, fill=MUTED)
        else:
            for ln in wrap(rest, f, w - 34, d):
                d.text((tx, y), ln, font=f, fill=MUTED)
                y += size + 10
            y -= size + 10
        y += size + gap
    return y


def panel(d, x, y, w, h, fill=PANEL, border=LINE, r=16):
    d.rounded_rectangle([x, y, x + w, y + h], radius=r, fill=fill, outline=border, width=2)


def table(d, cols, rows, x, y, w, ratios, size=24, head_color=PRIMARY, rowh=46, mono=None, avail=None):
    mono = mono or []
    if avail:
        rowh = max(50, min(86, int(avail // max(len(rows), 1))))
        size = max(20, min(27, rowh - 24))
    total = sum(ratios)
    widths = [int(w * r / total) for r in ratios]
    # cabecera
    d.rounded_rectangle([x, y, x + w, y + 44], radius=8, fill=PANEL2)
    cx = x + 14
    for i, c in enumerate(cols):
        d.text((cx, y + 11), c.upper(), font=font(20, True), fill=head_color)
        cx += widths[i]
    y += 52
    for j, row in enumerate(rows):
        if j % 2 == 0:
            d.rounded_rectangle([x, y - 6, x + w, y + rowh - 10], radius=6, fill=(15, 23, 42))
        cx = x + 14
        for i, cell in enumerate(row):
            f = font(size - 3, mono=i in mono)
            txt = str(cell)
            maxw = widths[i] - 18
            while tw(d, txt, f) > maxw and len(txt) > 4:
                txt = txt[:-2]
            if txt != str(cell):
                txt = txt[:-1] + "…"
            col = TEXT if i == 0 else MUTED
            d.text((cx, y), txt, font=f, fill=col)
            cx += widths[i]
        y += rowh
    return y


def box(d, x, y, w, h, title, sub="", color=PRIMARY, tsize=26, ssize=19):
    panel(d, x, y, w, h, fill=PANEL2, border=color, r=14)
    d.rectangle([x, y, x + 6, y + h], fill=color)
    tl = wrap(title, font(tsize, True), w - 44, d)[:3]
    sl = []
    for part in sub.split("\n"):
        if part.strip():
            sl += wrap(part, font(ssize), w - 44, d)
    sl = sl[:4]
    total_h = len(tl) * (tsize + 6) + (10 if sl else 0) + len(sl) * (ssize + 6)
    ty = y + max(16, (h - total_h) // 2)
    for ln in tl:
        d.text((x + 24, ty), ln, font=font(tsize, True), fill=TEXT)
        ty += tsize + 6
    ty += 10
    for ln in sl:
        d.text((x + 24, ty), ln, font=font(ssize), fill=MUTED)
        ty += ssize + 6


def arrow(d, x1, y1, x2, y2, color=MUTED):
    d.line([(x1, y1), (x2, y2)], fill=color, width=3)
    if abs(x2 - x1) > abs(y2 - y1):
        s = 1 if x2 > x1 else -1
        d.polygon([(x2, y2), (x2 - 12 * s, y2 - 7), (x2 - 12 * s, y2 + 7)], fill=color)
    else:
        s = 1 if y2 > y1 else -1
        d.polygon([(x2, y2), (x2 - 7, y2 - 12 * s), (x2 + 7, y2 - 12 * s)], fill=color)


def code_block(d, lines, x, y, w, size=22, title=None):
    h = 26 + len(lines) * (size + 12) + 20
    panel(d, x, y, w, h, fill=(8, 13, 26), border=LINE)
    if title:
        d.text((x + 20, y + 10), title, font=font(18, True), fill=PRIMARY)
        ty = y + 40
    else:
        ty = y + 18
    for ln in lines:
        col = MUTED
        if ln.strip().startswith("#"):
            col = (100, 116, 139)
        elif ":" in ln and not ln.strip().startswith("-"):
            k, v = ln.split(":", 1)
            d.text((x + 20, ty), k + ":", font=font(size, mono=True), fill=PRIMARY)
            d.text((x + 24 + tw(d, k + ":", font(size, mono=True)), ty), v,
                   font=font(size, mono=True), fill=TEXT)
            ty += size + 12
            continue
        d.text((x + 20, ty), ln, font=font(size, mono=True), fill=col)
        ty += size + 12
    return y + h


def picture(d, img, x, y, maxw, maxh, caption=None, border=PRIMARY):
    iw, ih = img.size
    sc = min(maxw / iw, maxh / ih)
    nw, nh = int(iw * sc), int(ih * sc)
    d.rounded_rectangle([x - 4, y - 4, x + nw + 4, y + nh + 4], radius=14, fill=PANEL2, outline=border, width=3)
    return nw, nh, (x, y)


def chip(d, x, y, text, color=PRIMARY, size=22):
    f = font(size, True)
    w = tw(d, text, f) + 34
    d.rounded_rectangle([x, y, x + w, y + 40], radius=20, fill=(15, 23, 42), outline=color, width=2)
    d.text((x + 17, y + 8), text, font=f, fill=color)
    return x + w + 12


# ----------------------------------------------------------------------------
# Contenido
# ----------------------------------------------------------------------------
S = []


def slide(kind, title, subtitle="", **kw):
    S.append(dict(kind=kind, title=title, subtitle=subtitle, **kw))


slide("cover", "MiniPedidos",
      "Cómo diseñamos, operamos y observamos un flujo de eventos en producción",
      chips=["3 Zookeeper + 3 brokers", "2 tópicos · 3 particiones · 3 réplicas", "Clúster RabbitMQ de 2 nodos"],
      notes=("Buenos días. Somos el equipo de MiniPedidos y vamos a presentar cómo integramos "
             "Apache Kafka y RabbitMQ en una arquitectura cloud native para procesar pedidos en tiempo real. "
             "En ocho minutos mostraremos la arquitectura, la justificación del diseño de tópicos, el flujo "
             "completo de eventos, la administración y supervisión de la plataforma, y una demostración en vivo."),
      dur=26)

slide("bullets", "Hilo conductor de la presentación",
      "De la arquitectura al dato: cómo se diseña, se opera y se observa un sistema de streaming",
      items=[("1. Arquitectura", "Clúster Kafka con Zookeeper, brokers y alta disponibilidad en Docker Compose."),
             ("2. Diseño de tópicos", "Dos tópicos, tres particiones y tres réplicas: qué resuelve cada decisión."),
             ("3. Eventos y flujo", "Estructura de los eventos y recorrido completo desde la API hasta la notificación."),
             ("4. Operación", "Administración de tópicos, consumer groups, retención y supervisión de offsets y lag."),
             ("5. Demostración", "Panel Angular, Kafka-UI, RabbitMQ Management y evidencias de resiliencia.")],
      notes=("La presentación sigue un hilo conductor de cinco bloques: primero la arquitectura, luego el diseño "
             "de tópicos, después el diseño de eventos y el flujo completo, a continuación la operación y "
             "supervisión de la plataforma, y cerramos con la demostración en vivo del sistema funcionando."),
      dur=24)

slide("flow", "Arquitectura general de la solución",
      "El frontend nunca habla con la base de datos ni con los brokers: todo pasa por el API Manager",
      steps=[("Angular 18", "Login OIDC\nJWT en cada llamada", PRIMARY),
             ("API Manager", "Valida JWT\nRate limit · ruteo", YELLOW),
             ("pedidos-service", "8080 · REST\nProductor y consumidor", GREEN),
             ("Kafka / Rabbit", "2 tópicos + 3 colas\nDLT y DLQ", ORANGE),
             ("Observabilidad", "Kafka-UI · lag\nManagement API", PRIMARY)],
      foot=["Kafka y Rabbit no compiten: Kafka retiene el historico y Rabbit orquesta tareas con reintento y descarte.",
            "Los servicios son independientes: si notificaciones se cae, la reserva de stock sigue funcionando.",
            "El mismo evento se publica por los dos canales, con un correlationId que permite seguirlo de punta a punta."],
      notes=("La arquitectura tiene cinco capas. El frontend Angular se autentica contra el IDaaS y obtiene un JWT. "
             "Todas las llamadas pasan por el API Manager, que valida el token antes de enrutar. El microservicio de "
             "pedidos publica el mismo evento por dos canales: Kafka para streaming y analitica, y RabbitMQ para el "
             "procesamiento de tareas. La capa de observabilidad la forman Kafka-UI, el panel de administracion y la "
             "API de gestion de RabbitMQ."),
      dur=30)

slide("table", "Kafka en Docker Compose: 3 Zookeeper + 3 brokers + Kafka-UI",
      "Un solo archivo levanta el clúster completo; Kafka-UI se conecta al clúster por la red interna",
      cols=["Servicio", "Imagen", "Puerto host", "Rol en el clúster"],
      rows=[["zk-1 / zk-2 / zk-3", "cp-zookeeper:7.6.1", "2181 / 2182 / 2183", "Quórum: elige líder de partición y guarda metadatos"],
            ["kafka-1", "cp-kafka:7.6.1", "9092", "Broker 1 · listener interno 29092"],
            ["kafka-2", "cp-kafka:7.6.1", "9093", "Broker 2 · listener interno 29092"],
            ["kafka-3", "cp-kafka:7.6.1", "9094", "Broker 3 · listener interno 29092"],
            ["kafka-ui", "provectuslabs/kafka-ui", "8085", "Administración visual de brokers, tópicos y mensajes"]],
      ratios=[3.0, 2.6, 2.2, 5.2],
      foot=["Cada broker declara dos listeners: INTERNAL para el tr\u00e1fico entre brokers y microservicios, EXTERNAL para tu m\u00e1quina.",
            "auto.create.topics.enable=false: los t\u00f3picos se crean solo por script o por el microservicio de administraci\u00f3n."],
      notes=("El docker-compose levanta tres nodos Zookeeper y tres brokers. Zookeeper mantiene el quórum: elige el "
             "líder de cada partición y guarda los metadatos del clúster; con tres nodos tolera la caída de uno. "
             "Cada broker expone dos listeners: uno interno, que es el que usan los brokers entre sí y los "
             "microservicios dentro de la red Docker, y uno externo para que puedas conectarte desde tu máquina. "
             "Kafka-UI se conecta por la red interna y entrega la administración visual en el puerto 8085."),
      dur=32)

slide("bullets", "Alta disponibilidad y tolerancia a fallos",
      "Qué pasa exactamente cuando un broker se cae: el sistema sigue procesando",
      items=[("Zookeeper con quórum 3", "tolera la pérdida de 1 nodo; sin quórum no hay elección de líder."),
             ("Replication factor 3", "cada partición tiene un líder y dos réplicas en brokers distintos."),
             ("min.insync.replicas = 2 + acks = all", "una escritura se confirma solo si al menos 2 réplicas la tienen: no se pierden datos confirmados."),
             ("Reelección automática", "si el líder cae, un seguidor del ISR toma el liderazgo en segundos y los consumidores se reconectan."),
             ("Productor idempotente", "enable.idempotence=true evita duplicados durante los reintentos."),
             ("RabbitMQ en clúster", "2 nodos con política ha-all: las colas se replican y sobreviven a la caída de un nodo.")],
      notes=("La tolerancia a fallos se apoya en cuatro decisiones. Zookeeper con tres nodos mantiene el quórum si cae "
             "uno. Cada partición tiene tres réplicas en brokers distintos, así que siempre hay copia. Con "
             "min.insync.replicas en dos y acks en all, una escritura solo se confirma cuando al menos dos réplicas "
             "la tienen, de modo que no se pierden datos ya confirmados. Y si el líder cae, un seguidor del ISR toma "
             "el liderazgo en segundos. En RabbitMQ replicamos las colas con la política ha-all en los dos nodos."),
      dur=32)

slide("twocol", "¿Por qué dos tópicos y no uno?",
      "Separar por responsabilidad permite escalar y retener cada flujo según su propia necesidad",
      left_title="pedidos-creados",
      left_items=["Evento de dominio: se creó un pedido.",
                  "Lo consumen inventario-group y auditoria-group.",
                  "Retención 7 días: reproceso y auditoría.",
                  "Volumen alto, escritura constante."],
      right_title="pedidos-estado",
      right_items=["Evento de cambio: el pedido pasó de PENDIENTE a RESERVADO.",
                  "Lo consume notificaciones-group.",
                  "Retención 7 días, pero se puede bajar sin afectar auditoría.",
                  "Permite reaccionar a cambios sin releer el histórico."],
      foot=["Regla práctica: un tópico por tipo de evento y por consumidor principal; si dos consumidores necesitan ritmos distintos, se separan.",
            "El costo de separar es bajo; el costo de mezclar flujos con distinta retención y volumen es alto."],
      notes=("Usamos dos tópicos porque representan dos momentos distintos del negocio. pedidos-creados es el evento "
             "de dominio: se creó un pedido, y lo consumen inventario y auditoría con grupos independientes. "
             "pedidos-estado registra los cambios de estado y lo consume notificaciones. Separarlos permite escalar y "
             "configurar retención de forma independiente: si mañana notificaciones necesita más historial, se ajusta "
             "solo ese tópico sin tocar el de creación, y un consumidor lento de notificaciones no frena la reserva de stock."),
      dur=30)

slide("kpi", "¿Por qué 3 particiones y 3 réplicas?",
      "Particiones = paralelismo y orden por pedido; réplicas = disponibilidad",
      kpis=[("3", "particiones", "3 consumidores en paralelo por grupo, uno por partición"),
            ("3", "réplicas", "tolera la caída de 1 broker sin perder datos"),
            ("2", "min.insync.replicas", "consistencia sin sacrificar disponibilidad"),
            ("≈3x", "throughput", "respecto de un tópico de una sola partición")],
      items=["La clave del mensaje es el pedidoId: todos los eventos de un mismo pedido caen en la misma partición y mantienen el orden.",
             "Con 3 particiones y concurrencia 3, cada instancia del servicio toma exactamente una partición: el balanceo es perfecto.",
             "3 réplicas con 3 brokers significa una réplica por broker: no hay un único punto de fallo.",
             "Si el volumen crece, se agregan particiones sin recrear el tópico ni detener a los consumidores."],
      notes=("Tres particiones porque queremos tres consumidores trabajando en paralelo por grupo, y porque la clave "
             "del mensaje es el identificador del pedido: así todos los eventos de un mismo pedido caen en la misma "
             "partición y conservan el orden. Tres réplicas porque con tres brokers cada partición tiene una copia por "
             "nodo, y el clúster tolera la caída de cualquiera de ellos. Con min.insync.replicas en dos mantenemos "
             "consistencia sin quedarnos sin servicio. Y si el volumen crece, agregamos particiones en caliente."),
      dur=32)

slide("table", "Diseño de los eventos",
      "Cada campo existe para responder una pregunta del negocio o de la operación",
      cols=["Campo", "Tipo", "Por qué está"],
      rows=[["pedidoId", "Long", "Clave del mensaje: garantiza orden por pedido y permite deduplicar"],
            ["cliente / producto", "String", "Datos mínimos para que inventario y notificaciones trabajen sin consultar la API"],
            ["cantidad", "int", "Regla de negocio: reserva de stock"],
            ["estado", "String", "PENDIENTE / RESERVADO / RECHAZADO: permite filtrar sin abrir el payload"],
            ["timestamp", "Instant", "Hora del dominio, no del broker: sirve para medir latencia real"],
            ["correlationId", "String", "Traza el mismo pedido entre Kafka, RabbitMQ y los logs"],
            ["version", "int", "Evolución del esquema sin romper consumidores antiguos"]],
      ratios=[2.4, 1.6, 8.0],
      notes=("El evento tiene siete campos y cada uno tiene una razón. El pedidoId es la clave del mensaje, lo que "
             "garantiza el orden por pedido y permite deduplicar. Cliente, producto y cantidad son los datos mínimos "
             "para que inventario y notificaciones trabajen sin volver a consultar la API. El estado permite filtrar "
             "sin abrir el payload. El timestamp es del dominio, no del broker, así podemos medir la latencia real de "
             "punta a punta. El correlationId permite seguir el mismo pedido entre Kafka, RabbitMQ y los logs. Y la "
             "versión permite evolucionar el esquema sin romper a los consumidores antiguos."),
      dur=34)

slide("flow", "Flujo completo de producción y consumo",
      "Un pedido, dos canales, tres consumidores y una notificación: todo en menos de un segundo",
      steps=[("POST /api/pedidos", "Valida el DTO\nresponde 202", PRIMARY),
             ("pedidos-creados", "clave = pedidoId\n3 particiones", GREEN),
             ("inventario-group", "Reserva stock\npublica estado", YELLOW),
             ("pedidos-estado", "cambio de estado", GREEN),
             ("notificaciones", "avisa al cliente", ORANGE),
             ("Panel Angular", "polling 3 s\nestado actualizado", PRIMARY)],
      foot=["El 202 Accepted desacopla al usuario del procesamiento: la API no espera a los consumidores.",
            "El correlationId viaja en los dos eventos: permite reconstruir la traza completa de un pedido en los logs.",
            "Si un consumidor se cae, el mensaje permanece en el tópico y se procesa al reconectar."],
      notes=("El flujo completo: el frontend hace un POST y el servicio valida el DTO con Bean Validation y responde "
             "202 Accepted, es decir, aceptado para procesamiento asíncrono. Publica en pedidos-creados usando el "
             "pedidoId como clave. El grupo de inventario consume, reserva stock y publica un evento de cambio de "
             "estado en pedidos-estado. El grupo de notificaciones lo consume y avisa al cliente. El panel Angular "
             "refresca cada tres segundos y muestra el pedido ya en estado RESERVADO. En paralelo, el grupo de "
             "auditoría registra todo sin interferir."),
      dur=32)

slide("image", "Comportamiento reactivo en tiempo real",
      "El estado cambia solo: el usuario no recarga ni vuelve a consultar manualmente",
      image="02-dashboard.png",
      items=["El pedido nace PENDIENTE y pasa a RESERVADO sin intervención del usuario.",
             "El panel refresca cada 3 s y refleja el estado que dejó el consumidor.",
             "Los contadores se calculan sobre el estado real, no sobre lo que envió el frontend.",
             "Latencia observada de punta a punta: menos de 1 segundo."],
      notes=("Aquí se ve el comportamiento reactivo. El usuario crea un pedido y el panel lo muestra como PENDIENTE; "
             "sin que nadie recargue nada, el consumidor de inventario lo procesa y el pedido aparece como RESERVADO. "
             "El panel refresca cada tres segundos y los contadores se calculan sobre el estado real que devuelve el "
             "backend. La latencia de punta a punta que medimos es menor a un segundo."),
      dur=30)

slide("image", "Kafka-UI y panel de administración",
      "Los mismos datos por dos vías: la herramienta visual y la API de administración propia",
      image="03-kafka.png",
      items=["4 tópicos, 3 particiones cada uno, réplicas [1,2,3] e ISR 3/3.",
             "Líderes distribuidos: P0 en broker 1, P1 en broker 2, P2 en broker 3.",
             "Retención y min.insync.replicas visibles y editables en caliente.",
             "Consumer groups con 3 miembros en estado Stable."],
      notes=("Esta es la vista de administración. Se ven los cuatro tópicos con tres particiones cada uno, las "
             "réplicas 1, 2 y 3 y el ISR completo en 3 de 3. Los líderes están distribuidos entre los tres brokers, "
             "lo que confirma que el balanceo es real. La retención y el min.insync.replicas se ven y se pueden "
             "cambiar en caliente. Abajo, los tres consumer groups aparecen estables con tres miembros cada uno. "
             "La misma información está disponible en Kafka-UI, en el puerto 8085."),
      dur=32)

slide("table", "Administración de tópicos y configuraciones",
      "El microservicio de administración usa el AdminClient de Kafka: no hay scripts mágicos",
      cols=["Operación", "Endpoint", "API de Kafka"],
      rows=[["Listar y describir", "GET /api/kafka/topics/detalle", "listTopics + describeTopics"],
            ["Crear tópico", "POST /api/kafka/topics", "createTopics"],
            ["Agregar particiones", "POST /api/kafka/topics/{t}/partitions", "createPartitions"],
            ["Ver configuraciones", "GET /api/kafka/topics/{t}/configs", "describeConfigs"],
            ["Modificar en caliente", "PATCH /api/kafka/topics/{t}/configs", "incrementalAlterConfigs"],
            ["Eliminar tópico", "DELETE /api/kafka/topics/{t}", "deleteTopics"],
            ["Grupos y lag", "GET /api/kafka/groups/{g}/lag", "listConsumerGroupOffsets + listOffsets"]],
      ratios=[3.2, 5.4, 5.4],
      notes=("Toda la administración pasa por un microservicio propio que usa el AdminClient de Kafka. Permite listar y "
             "describir, crear tópicos, agregar particiones, leer y modificar configuraciones en caliente, eliminar "
             "tópicos y calcular el lag de cualquier grupo. No dependemos de la consola: cualquier operación queda "
             "detrás de un endpoint REST, lo que la hace reproducible y automatizable."),
      dur=30)

slide("twocol", "Consumer groups: balanceo y resiliencia",
      "Tres grupos, tres particiones, tres miembros: cada uno procesa exactamente una partición",
      left_title="Cómo se reparte la carga",
      left_items=["inventario-group: 3 miembros, una partición cada uno.",
                  "auditoria-group: lee el mismo tópico con otro grupo (fan-out).",
                  "notificaciones-group: consume pedidos-estado.",
                  "Si una instancia muere, el coordinador reasigna sus particiones."],
      right_title="Qué garantiza",
      right_items=["AckMode.RECORD y auto-commit desactivado: no se pierden offsets confirmados.",
                   "Máximo 3 instancias útiles por grupo con 3 particiones.",
                   "Escalar a más instancias deja consumidores inactivos: hay que sumar particiones.",
                   "Cada grupo avanza a su ritmo sin frenar a los demás."],
      foot=["Con 3 particiones el paralelismo máximo real es 3; para escalar más hay que crear particiones y redistribuir claves.",
            "El lag por partición es la señal de alerta: si crece sostenidamente, falta capacidad o hay un consumidor bloqueado."],
      notes=("Los consumer groups son la pieza que permite escalar horizontalmente. Cada grupo tiene tres miembros y "
             "el tópico tres particiones, así que cada miembro procesa exactamente una partición. Auditoría usa un "
             "grupo distinto sobre el mismo tópico, lo que produce fan-out: ambos reciben todos los eventos. Si una "
             "instancia muere, el coordinador reasigna sus particiones a las sobrevivientes. Usamos confirmación por "
             "registro y auto-commit desactivado para no perder offsets ya confirmados."),
      dur=32)

slide("image", "Supervisión: offsets, lag y distribución",
      "El lag es el termómetro del sistema: dice si los consumidores alcanzan a los productores",
      image="05-lag.png",
      items=["Committed vs log-end offset por partición, y lag resultante.",
             "Lag 0 sostenido = consumidores al día.",
             "Lag creciente = consumidores más lentos que los productores.",
             "Distribución despareja = clave mal elegida o particiones desbalanceadas."],
      notes=("Para supervisar usamos tres métricas. Los offsets committed contra el log-end por partición, que dan el "
             "lag. La distribución del consumo entre particiones. Y el estado de los miembros del grupo. Un lag cero "
             "sostenido significa que los consumidores están al día. Un lag que crece de forma sostenida indica que los "
             "consumidores son más lentos que los productores: hay que escalar o revisar el procesamiento. Y una "
             "distribución muy despareja suele delatar una clave mal elegida."),
      dur=32)

slide("flow", "Errores: reintentos, DLT y DLQ",
      "Un mensaje defectuoso no puede detener el flujo: se aísla, se registra y se sigue",
      steps=[("Mensaje", "llega al listener", PRIMARY),
             ("Validación", "payload inválido\n→ rechazo inmediato", YELLOW),
             ("Reintentos", "2 intentos\ncada 1 s", ORANGE),
             ("DLT / DLQ", "pedidos-creados.DLT\npedidos.dlq", RED),
             ("Alerta y análisis", "log con contexto\nreproceso controlado", PRIMARY)],
      foot=["En RabbitMQ el rechazo usa AmqpRejectAndDontRequeueException: el mensaje va directo a la DLQ.",
            "En Kafka el DefaultErrorHandler reintenta dos veces y luego publica en el topico .DLT con el error en las cabeceras.",
            "Los reintentos de Rabbit usan backoff con multiplicador 2.0 y máximo 3 intentos antes de descartar."],
      notes=("El manejo de errores tiene tres capas. Primero, validación en el borde: un payload inválido se rechaza "
             "con 400 y nunca llega al tópico. Segundo, validación en el consumidor: si el producto es inválido se "
             "lanza una excepción no reintentable. Tercero, reintentos con backoff fijo de dos intentos cada un "
             "segundo y, si se agotan, el mensaje se publica en el tópico de mensajes muertos. En RabbitMQ el "
             "equivalente es la DLQ por cola. Todo queda registrado en el log con el correlationId."),
      dur=30)

slide("image", "RabbitMQ: clúster de 2 nodos, 3 colas con DLQ",
      "Kafka y Rabbit conviven: Kafka para streaming y retención, Rabbit para tareas con reintento y descarte",
      image="04-rabbit.png",
      items=["2 nodos unidos con join_cluster y política ha-all.",
             "3 colas de negocio + 3 DLQ, cada una con su dead-letter-exchange.",
             "Exchange direct para ruteo exacto y topic para patrones.",
             "pedidos.dlq con 2 mensajes: evidencia de mensajes rechazados y preservados."],
      notes=("RabbitMQ cumple otro rol. Tenemos dos nodos unidos en clúster con la política ha-all, tres colas de "
             "negocio y tres colas de mensajes muertos, cada una con su dead-letter-exchange. Usamos un exchange "
             "direct para ruteo exacto y un exchange topic para patrones. En la imagen se ve pedidos.dlq con dos "
             "mensajes: son los pedidos que el consumidor rechazó, preservados para análisis en lugar de perderse. "
             "Kafka y Rabbit conviven sin interferirse."),
      dur=32)

slide("flow", "Seguridad: IDaaS, OAuth 2.0/OIDC y JWT",
      "El token se emite una vez, se valida en el borde y viaja en cada llamada",
      steps=[("Usuario", "credenciales\nen el login", PRIMARY),
             ("IDaaS", "tenant + usuarios\nOAuth 2.0 / OIDC", YELLOW),
             ("JWT", "sub · roles · iss\nexp", GREEN),
             ("API Manager", "valida firma\ny expiración", ORANGE),
             ("Backend", "filtro JWT\n401 o 200", PRIMARY)],
      foot=["El token se valida dos veces: en el API Manager y en el filtro del backend.",
            "El frontend guarda el JWT en el navegador y un interceptor lo agrega a cada peticion HTTP.",
            "Sin token o con token vencido la respuesta es 401 con un cuerpo JSON descriptivo."],
      notes=("En seguridad, el usuario se autentica contra el IDaaS del tenant, que emite un JWT con OAuth 2.0 y "
             "OpenID Connect. Ese token trae el sujeto, los roles, el emisor y la expiración. El frontend lo adjunta "
             "en cada llamada, el API Manager valida la firma y la vigencia, y el backend vuelve a validarlo con un "
             "filtro propio. Si el token falta o está vencido, la respuesta es 401; si es válido, la petición pasa y "
             "los roles quedan disponibles para autorizar."),
      dur=30)

slide("table", "Casos de uso de streaming y políticas ajustadas",
      "Cada necesidad funcional se resuelve con una decisión de administración distinta",
      cols=["Caso de uso", "Decisión de administración", "Por qué"],
      rows=[["Reserva de stock en tiempo real", "3 particiones + grupo de 3", "Paralelismo sin perder orden por pedido"],
            ["Auditoría y trazabilidad", "Grupo independiente + retención 7 días", "Reproceso del histórico sin afectar negocio"],
            ["Notificación al cliente", "Tópico separado + retención corta", "Se puede purgar sin perder auditoría"],
            ["Incidentes y mensajes inválidos", "DLT con retención 14 días", "Análisis posterior y reproceso controlado"],
            ["Picos de demanda", "Compresión snappy + linger 20 ms", "Menos red y mejor throughput por lote"]],
      ratios=[4.0, 5.2, 5.6],
      notes=("Cada caso de uso se traduce en una decisión concreta. Para reserva de stock, tres particiones y un grupo "
             "de tres, que da paralelismo sin perder el orden por pedido. Para auditoría, un grupo independiente y "
             "siete días de retención, lo que permite reprocesar el histórico sin afectar el negocio. Para "
             "notificaciones, un tópico separado con retención más corta, que se puede purgar sin perder auditoría. "
             "Para incidentes, la DLT con catorce días. Y para picos de demanda, compresión y batching."),
      dur=32)

slide("closing", "Cierre",
      "Arquitectura reproducible, operación observable y fallos contenidos",
      items=["3 Zookeeper + 3 brokers + Kafka-UI en un solo docker-compose.",
             "2 tópicos × 3 particiones × 3 réplicas, con retención y min.insync.replicas justificados.",
             "Flujo end-to-end verificado: PENDIENTE → RESERVADO → notificación.",
             "Errores aislados en DLT y DLQ, sin detener el procesamiento.",
             "Repositorio: github.com/Kenpina0/minipedidos-kafka"],
      notes=("Para cerrar: la arquitectura es reproducible con un solo docker-compose, el diseño de tópicos está "
             "justificado con números, el flujo completo está verificado de punta a punta, y los errores se aíslan en "
             "DLT y DLQ sin detener el procesamiento. Todo el código está en el repositorio. Muchas gracias, quedamos "
             "atentos a sus preguntas."),
      dur=26)

TOTAL = len(S)


# ----------------------------------------------------------------------------
# Render
# ----------------------------------------------------------------------------
def render(idx, s):
    img, d = canvas()
    kind = s["kind"]

    if kind == "cover":
        # panel decorativo
        d.rounded_rectangle([1100, 180, 1830, 900], radius=24, fill=PANEL, outline=LINE, width=2)
        for i, (lbl, val) in enumerate([("ZOOKEEPER", "3"), ("BROKERS", "3"), ("TÓPICOS", "2"),
                                        ("PARTICIONES", "3"), ("RÉPLICAS", "3"), ("GRUPOS", "3")]):
            x = 1140 + (i % 3) * 225
            y = 230 + (i // 3) * 230
            d.text((x, y), val, font=font(88, True), fill=PRIMARY if i < 2 else ORANGE)
            d.text((x, y + 100), lbl, font=font(20, True), fill=MUTED)
        d.text((1140, 720), "docker compose up -d", font=font(24, mono=True), fill=GREEN)
        d.text((1140, 760), "→ 6 contenedores + UI", font=font(24, mono=True), fill=MUTED)

        d.text((90, 300), "MINIPEDIDOS", font=font(26, True), fill=PRIMARY)
        d.text((90, 350), "Streaming de pedidos", font=font(76, True), fill=TEXT)
        d.text((90, 445), "con Kafka y RabbitMQ", font=font(76, True), fill=PRIMARY)
        y = 570
        for ln in wrap(s["subtitle"], font(30), 930, d):
            d.text((90, y), ln, font=font(30), fill=MUTED)
            y += 44
        y += 24
        for c in s["chips"]:
            chip(d, 90, y, c, ORANGE if "Rabbit" in c else PRIMARY)
            y += 56
        d.text((90, 940), "Evaluación Parcial N°6  ·  Desarrollo Cloud Native I  ·  2025",
               font=font(24), fill=MUTED)
        d.text((90, 980), "Integrante: ______________________", font=font(24), fill=(100, 116, 139))
        footer(d, idx, TOTAL)
        return img

    if kind == "closing":
        y = header(d, "CIERRE", s["title"], s["subtitle"])
        panel(d, 90, y + 10, 1740, 470)
        bullets(d, s["items"], 130, y + 50, 1660, size=32, gap=26)
        d.text((90, y + 520), "github.com/Kenpina0/minipedidos-kafka", font=font(30, True), fill=PRIMARY)
        footer(d, idx, TOTAL)
        return img

    y = header(d, "", s["title"], s["subtitle"])

    if kind == "bullets":
        bullets(d, s["items"], 110, y + 30, 1700, size=32, gap=38)

    elif kind == "table":
        ty = table(d, s["cols"], s["rows"], 90, y + 10, 1740, s["ratios"], size=25,
                   avail=H - 130 - (y + 10) - (90 if s.get("foot") else 0))
        if s.get("foot"):
            bullets(d, s["foot"], 110, ty + 34, 1700, size=29, gap=28)

    elif kind == "flow":
        steps = s["steps"]
        n = len(steps)
        gap = 40
        bw = (1740 - gap * (n - 1)) // n
        bh = 300
        by = y + 55
        for i, (t, sub, col) in enumerate(steps):
            x = 90 + i * (bw + gap)
            box(d, x, by, bw, bh, t, sub, col, tsize=28, ssize=21)
            if i < n - 1:
                arrow(d, x + bw + 6, by + bh // 2, x + bw + gap - 8, by + bh // 2, col)
        d.text((90, by + bh + 34), "\u2192  cada flecha representa un salto as\u00edncrono: ning\u00fan servicio espera bloqueado al siguiente",
               font=font(25), fill=MUTED)
        if s.get("foot"):
            bullets(d, s["foot"], 110, by + bh + 96, 1700, size=31, gap=32)

    elif kind == "kpi":
        kpis = s["kpis"]
        n = len(kpis)
        gap = 30
        bw = (1740 - gap * (n - 1)) // n
        for i, (val, lbl, desc) in enumerate(kpis):
            x = 90 + i * (bw + gap)
            panel(d, x, y + 10, bw, 210, fill=PANEL2, border=PRIMARY)
            d.text((x + 30, y + 30), val, font=font(76, True), fill=PRIMARY)
            d.text((x + 30, y + 125), lbl.upper(), font=font(22, True), fill=ORANGE)
            ty = y + 160
            for ln in wrap(desc, font(19), bw - 50, d)[:2]:
                d.text((x + 30, ty), ln, font=font(19), fill=MUTED)
                ty += 24
        bullets(d, s["items"], 110, y + 275, 1700, size=30, gap=30)

    elif kind == "twocol":
        cw = 830
        for i, (title, items) in enumerate([(s["left_title"], s["left_items"]), (s["right_title"], s["right_items"])]):
            x = 90 + i * (cw + 80)
            col = PRIMARY if i == 0 else ORANGE
            panel(d, x, y + 10, cw, 470, fill=PANEL, border=col)
            d.text((x + 34, y + 40), title, font=font(34, True), fill=col)
            d.line([(x + 34, y + 92), (x + cw - 34, y + 92)], fill=LINE, width=2)
            bullets(d, items, x + 34, y + 125, cw - 70, size=27, gap=30, color=col)
        if s.get("foot"):
            bullets(d, s["foot"], 110, y + 520, 1700, size=29, gap=28)

    elif kind == "image":
        path = os.path.join(SHOTS, s["image"])
        im = Image.open(path)
        maxw, maxh = 1100, 650
        iw, ih = im.size
        sc = min(maxw / iw, maxh / ih)
        nw, nh = int(iw * sc), int(ih * sc)
        px, py = 90, y + 20
        d.rounded_rectangle([px - 5, py - 5, px + nw + 5, py + nh + 5], radius=14,
                            fill=PANEL2, outline=PRIMARY, width=3)
        img.paste(im.resize((nw, nh), Image.LANCZOS), (px, py))
        bx = px + nw + 50
        bw = 1920 - bx - 90
        d.text((bx, py + 4), "EVIDENCIA EN VIVO", font=font(22, True), fill=ORANGE)
        bullets(d, s["items"], bx, py + 50, bw, size=25, gap=22)

    footer(d, idx, TOTAL)
    return img


def main():
    paths, durations, narrations = [], [], []
    for i, s in enumerate(S, start=1):
        img = render(i, s)
        p = os.path.join(OUT, f"slide-{i:02d}.png")
        img.save(p, "PNG")
        paths.append(p)
        durations.append(s["dur"])
        narrations.append(s["notes"])
        print("ok", p)

    # ---- PPTX ----
    from pptx import Presentation
    from pptx.util import Inches
    prs = Presentation()
    prs.slide_width = Inches(13.333)
    prs.slide_height = Inches(7.5)
    blank = prs.slide_layouts[6]
    for p, note in zip(paths, narrations):
        sl = prs.slides.add_slide(blank)
        sl.shapes.add_picture(p, 0, 0, width=prs.slide_width, height=prs.slide_height)
        sl.notes_slide.notes_text_frame.text = note
    pptx_path = os.path.join(BASE, "EP6_MiniPedidos_Kafka.pptx")
    prs.save(pptx_path)
    print("pptx", pptx_path)

    # ---- SRT ----
    def ts(t):
        h = int(t // 3600); m = int((t % 3600) // 60); sec = t % 60
        return f"{h:02d}:{m:02d}:{sec:06.3f}".replace(".", ",")

    lines, t = [], 0.0
    for i, (note, dur) in enumerate(zip(narrations, durations), start=1):
        # partir la narracion en trozos de ~14 palabras para subtitulos legibles
        words = note.split()
        chunks, cur = [], []
        for w_ in words:
            cur.append(w_)
            if len(cur) >= 13:
                chunks.append(" ".join(cur)); cur = []
        if cur:
            chunks.append(" ".join(cur))
        step = dur / max(len(chunks), 1)
        for c in chunks:
            lines.append(f"{len(lines)+1}\n{ts(t)} --> {ts(t+step-0.05)}\n{c}\n")
            t += step
    srt_path = os.path.join(BASE, "EP6_subtitulos.srt")
    with open(srt_path, "w", encoding="utf-8") as fh:
        fh.write("\n".join(lines))
    print("srt", srt_path)

    with open(os.path.join(BASE, "duraciones.json"), "w", encoding="utf-8") as fh:
        json.dump({"slides": paths, "durations": durations, "total": sum(durations)}, fh, indent=2)
    print("TOTAL seg:", sum(durations), "=", round(sum(durations) / 60, 2), "min")


if __name__ == "__main__":
    main()
