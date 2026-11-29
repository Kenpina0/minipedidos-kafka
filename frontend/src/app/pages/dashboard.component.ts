import { Component, OnDestroy, OnInit, ChangeDetectorRef } from '@angular/core';
import { CommonModule } from '@angular/common';
import { FormsModule } from '@angular/forms';
import { ApiService, Pedido, PedidoRequest } from '../core/api.service';

@Component({
  selector: 'app-dashboard',
  standalone: true,
  imports: [CommonModule, FormsModule],
  template: `
    <header class="page-head">
      <div>
        <h1>Pedidos en tiempo real</h1>
        <p>Los pedidos se publican en Kafka y RabbitMQ; el estado se actualiza automáticamente cada 3 s.</p>
      </div>
      <div class="row">
        <span class="badge" [class.badge-ok]="vivo">● {{ vivo ? 'Actualización activa' : 'Detenida' }}</span>
        <button class="btn btn-sm" (click)="cargar()">Refrescar</button>
      </div>
    </header>

    <div class="alert alert-error" *ngIf="error">{{ error }}</div>
    <div class="alert alert-ok" *ngIf="mensaje">{{ mensaje }}</div>

    <section class="grid grid-4" style="margin-bottom:1.2rem">
      <div class="card kpi">
        <div class="label">Pedidos totales</div>
        <div class="value">{{ pedidos.length }}</div>
      </div>
      <div class="card kpi">
        <div class="label">Pendientes</div>
        <div class="value" style="color:var(--warning)">{{ contar('PENDIENTE') }}</div>
      </div>
      <div class="card kpi">
        <div class="label">Reservados</div>
        <div class="value" style="color:var(--success)">{{ contar('RESERVADO') }}</div>
      </div>
      <div class="card kpi">
        <div class="label">Rechazados / error</div>
        <div class="value" style="color:var(--danger)">{{ contar('ERROR') + contar('RECHAZADO') }}</div>
      </div>
    </section>

    <div class="grid grid-2">
      <!-- Formulario -->
      <section class="card">
        <h2>Nuevo pedido</h2>
        <p class="small">POST /api/pedidos → 202 Accepted → evento a <span class="mono">pedidos-creados</span> y a las 3 colas Rabbit.</p>
        <form (ngSubmit)="crear()" style="margin-top:1rem">
          <div class="field">
            <label for="cliente">Cliente</label>
            <input id="cliente" name="cliente" [(ngModel)]="form.cliente" placeholder="Ana Torres" required maxlength="80">
          </div>
          <div class="field">
            <label for="producto">Producto</label>
            <input id="producto" name="producto" [(ngModel)]="form.producto" placeholder="Teclado Mecánico" required maxlength="120">
          </div>
          <div class="field">
            <label for="cantidad">Cantidad</label>
            <input id="cantidad" name="cantidad" type="number" min="1" [(ngModel)]="form.cantidad" required>
          </div>
          <div class="row">
            <button class="btn btn-primary" type="submit" [disabled]="enviando">
              {{ enviando ? 'Enviando…' : 'Crear pedido' }}
            </button>
            <button class="btn btn-sm" type="button" (click)="forzarDlqKafka()">Forzar DLT Kafka</button>
            <button class="btn btn-sm btn-danger" type="button" (click)="forzarDlqRabbit()">Forzar DLQ Rabbit</button>
          </div>
        </form>
      </section>

      <!-- Listado -->
      <section class="card">
        <div class="row" style="margin-bottom:.6rem">
          <h2 style="margin:0">Últimos pedidos</h2>
          <div class="spacer"></div>
          <span class="small muted">ordenados por id ↓</span>
        </div>
        <div class="scroll-x">
          <table>
            <thead>
              <tr><th>ID</th><th>Cliente</th><th>Producto</th><th>Cant.</th><th>Estado</th></tr>
            </thead>
            <tbody>
              <tr *ngFor="let p of ordenados" [class.nuevo]="p.pedidoId === ultimoId">
                <td class="mono">{{ p.pedidoId }}</td>
                <td>{{ p.cliente }}</td>
                <td>{{ p.producto }}</td>
                <td>{{ p.cantidad }}</td>
                <td>
                  <span class="badge"
                        [class.badge-warn]="p.estado === 'PENDIENTE'"
                        [class.badge-ok]="p.estado === 'RESERVADO'"
                        [class.badge-danger]="p.estado === 'ERROR' || p.estado === 'RECHAZADO'">
                    {{ p.estado }}
                  </span>
                </td>
              </tr>
              <tr *ngIf="!pedidos.length">
                <td colspan="5" class="muted small">Aún no hay pedidos. Crea el primero desde el formulario.</td>
              </tr>
            </tbody>
          </table>
        </div>
      </section>
    </div>

    <section class="card" style="margin-top:1.2rem">
      <h2>Flujo del evento</h2>
      <div class="flow">
        <div class="step"><span class="n">1</span><div><strong>API REST</strong><p class="small">Valida el payload con Bean Validation y responde 202.</p></div></div>
        <div class="arrow">→</div>
        <div class="step"><span class="n">2</span><div><strong>pedidos-creados</strong><p class="small">Kafka, clave = pedidoId (orden garantizado por partición).</p></div></div>
        <div class="arrow">→</div>
        <div class="step"><span class="n">3</span><div><strong>inventario-group</strong><p class="small">Reserva stock y publica en pedidos-estado.</p></div></div>
        <div class="arrow">→</div>
        <div class="step"><span class="n">4</span><div><strong>notificaciones-group</strong><p class="small">Consume el cambio de estado y notifica al cliente.</p></div></div>
      </div>
    </section>
  `,
  styles: [`
    .page-head { display: flex; justify-content: space-between; align-items: flex-start; gap: 1rem; margin-bottom: 1.2rem; flex-wrap: wrap; }
    tr.nuevo td { background: rgba(56,189,248,.10); animation: pulso 1.6s ease-out; }
    @keyframes pulso { from { background: rgba(56,189,248,.35); } to { background: rgba(56,189,248,.10); } }
    .flow { display: flex; align-items: center; gap: .8rem; flex-wrap: wrap; margin-top: .8rem; }
    .step { display: flex; gap: .6rem; align-items: flex-start; background: var(--bg-soft); border: 1px solid var(--border); border-radius: 12px; padding: .7rem .9rem; flex: 1 1 200px; }
    .step .n { width: 24px; height: 24px; border-radius: 50%; background: rgba(56,189,248,.15); color: var(--primary); display: grid; place-items: center; font-weight: 700; font-size: .8rem; flex: 0 0 auto; }
    .arrow { color: var(--muted); font-size: 1.2rem; }
    @media (max-width: 800px) { .arrow { display: none; } }
  `]
})
export class DashboardComponent implements OnInit, OnDestroy {
  pedidos: Pedido[] = [];
  form: PedidoRequest = { cliente: '', producto: '', cantidad: 1 };
  enviando = false;
  vivo = true;
  error = '';
  mensaje = '';
  ultimoId: number | null = null;

  private timer?: ReturnType<typeof setInterval>;

  constructor(private api: ApiService, private cdr: ChangeDetectorRef) {}

  ngOnInit(): void {
    this.cargar();
    this.timer = setInterval(() => this.cargar(true), 3000);
  }

  ngOnDestroy(): void {
    if (this.timer) clearInterval(this.timer);
  }

  get ordenados(): Pedido[] {
    return [...this.pedidos].sort((a, b) => b.pedidoId - a.pedidoId).slice(0, 12);
  }

  contar(estado: string): number {
    return this.pedidos.filter((p) => p.estado === estado).length;
  }

  cargar(silencioso = false): void {
    this.api.listarPedidos().subscribe({
      next: (data) => {
        this.pedidos = data;
        this.vivo = true;
        this.error = '';
        this.cdr.detectChanges();
      },
      error: () => {
        this.vivo = false;
        if (!silencioso) this.error = 'No se pudo obtener la lista de pedidos.';
        this.cdr.detectChanges();
      }
    });
  }

  crear(): void {
    this.error = '';
    this.mensaje = '';
    this.enviando = true;
    this.api.crearPedido(this.form).subscribe({
      next: (p) => {
        this.enviando = false;
        this.ultimoId = p.pedidoId;
        this.mensaje = `Pedido ${p.pedidoId} aceptado (202). Evento publicado en Kafka y RabbitMQ.`;
        this.form = { cliente: '', producto: '', cantidad: 1 };
        this.cargar();
      },
      error: (err) => {
        this.enviando = false;
        this.error = err?.error?.mensaje ?? 'Error al crear el pedido (revisa los campos).';
      }
    });
  }

  forzarDlqKafka(): void {
    this.form = { cliente: 'Carlos Ruiz', producto: 'ERROR', cantidad: 1 };
    this.mensaje = 'producto=ERROR provoca IllegalArgumentException en el consumidor → pedidos-creados.DLT';
    this.crear();
  }

  forzarDlqRabbit(): void {
    this.form = { cliente: 'ERROR', producto: 'Mouse', cantidad: 1 };
    this.mensaje = 'cliente=ERROR provoca AmqpRejectAndDontRequeueException → pedidos.dlq';
    this.crear();
  }
}
