import { Injectable } from '@angular/core';
import { HttpClient, HttpParams } from '@angular/common/http';
import { Observable } from 'rxjs';

/* ============================ Modelos ============================ */

export interface Pedido {
  pedidoId: number;
  cliente: string;
  producto: string;
  cantidad: number;
  estado: string;
  timestamp: string;
  correlationId: string;
}

export interface PedidoRequest {
  cliente: string;
  producto: string;
  cantidad: number;
}

export interface ParticionInfo {
  partition: number;
  leader: number | null;
  replicas: number[];
  isr: number[];
}

export interface TopicoInfo {
  name: string;
  internal: boolean;
  partitionCount: number;
  partitions: ParticionInfo[];
  configs: Record<string, string>;
  messageCount?: number;
}

export interface GrupoInfo {
  groupId: string;
  state: string;
  memberCount: number;
  members: string[];
  assignedPartitions: string[];
}

export interface LagEntry {
  topic: string;
  partition: number;
  committedOffset: number;
  logEndOffset: number;
  lag: number;
}

export interface ConsumerLag {
  groupId: string;
  totalLag: number;
  partitions: LagEntry[];
}

export interface ColaRabbit {
  name: string;
  messages?: number;
  consumers?: number;
  state?: string;
  durable?: boolean;
  arguments?: Record<string, unknown>;
}

export interface ExchangeRabbit {
  name: string;
  type: string;
  durable?: boolean;
}

export interface BindingRabbit {
  source: string;
  destination: string;
  destination_type: string;
  routing_key: string;
}

/* ============================ Servicio ============================ */

@Injectable({ providedIn: 'root' })
export class ApiService {
  // En docker-compose el frontend se sirve con nginx que hace proxy_pass
  // de /api hacia cada microservicio (ver nginx.conf).
  private readonly pedidosBase = '/api';
  private readonly kafkaBase = '/kafka-api/api/kafka';
  private readonly rabbitBase = '/rabbit-api/api/rabbit';

  constructor(private http: HttpClient) {}

  /* ---------------------------- Pedidos ---------------------------- */
  listarPedidos(): Observable<Pedido[]> {
    return this.http.get<Pedido[]>(`${this.pedidosBase}/pedidos`);
  }

  obtenerPedido(id: number): Observable<Pedido> {
    return this.http.get<Pedido>(`${this.pedidosBase}/pedidos/${id}`);
  }

  crearPedido(req: PedidoRequest): Observable<Pedido> {
    return this.http.post<Pedido>(`${this.pedidosBase}/pedidos`, req);
  }

  /* ----------------------------- Kafka ----------------------------- */
  listarTopicos(): Observable<TopicoInfo[]> {
    return this.http.get<TopicoInfo[]>(`${this.kafkaBase}/topics/detalle`);
  }

  crearTopico(body: { name: string; partitions: number; replicationFactor: number; configs?: Record<string, string> }): Observable<unknown> {
    return this.http.post(`${this.kafkaBase}/topics`, body);
  }

  eliminarTopico(name: string): Observable<unknown> {
    return this.http.delete(`${this.kafkaBase}/topics/${encodeURIComponent(name)}`);
  }

  modificarConfig(name: string, configs: Record<string, string>): Observable<unknown> {
    return this.http.patch(`${this.kafkaBase}/topics/${encodeURIComponent(name)}/configs`, configs);
  }

  listarGrupos(): Observable<GrupoInfo[]> {
    return this.http.get<GrupoInfo[]>(`${this.kafkaBase}/groups`);
  }

  lagDeGrupo(groupId: string): Observable<ConsumerLag> {
    return this.http.get<ConsumerLag>(`${this.kafkaBase}/groups/${encodeURIComponent(groupId)}/lag`);
  }

  /* ----------------------------- Rabbit ---------------------------- */
  listarColas(): Observable<ColaRabbit[]> {
    return this.http.get<ColaRabbit[]>(`${this.rabbitBase}/queues`);
  }

  crearCola(body: { name: string; durable: boolean; arguments?: Record<string, unknown> }): Observable<unknown> {
    return this.http.post(`${this.rabbitBase}/queues`, body);
  }

  eliminarCola(name: string): Observable<unknown> {
    return this.http.delete(`${this.rabbitBase}/queues/${encodeURIComponent(name)}`);
  }

  listarExchanges(): Observable<ExchangeRabbit[]> {
    return this.http.get<ExchangeRabbit[]>(`${this.rabbitBase}/exchanges`);
  }

  crearExchange(body: { name: string; type: string; durable: boolean }): Observable<unknown> {
    return this.http.post(`${this.rabbitBase}/exchanges`, body);
  }

  eliminarExchange(name: string): Observable<unknown> {
    return this.http.delete(`${this.rabbitBase}/exchanges/${encodeURIComponent(name)}`);
  }

  listarBindings(): Observable<BindingRabbit[]> {
    return this.http.get<BindingRabbit[]>(`${this.rabbitBase}/bindings`);
  }

  crearBinding(body: { destination: string; destinationType: string; exchange: string; routingKey: string }): Observable<unknown> {
    return this.http.post(`${this.rabbitBase}/bindings`, body);
  }

  overviewRabbit(): Observable<Record<string, unknown>> {
    return this.http.get<Record<string, unknown>>(`${this.rabbitBase}/overview`);
  }
}
