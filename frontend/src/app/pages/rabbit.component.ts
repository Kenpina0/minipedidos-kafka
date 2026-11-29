import { Component, OnInit, ChangeDetectorRef } from '@angular/core';
import { CommonModule } from '@angular/common';
import { FormsModule } from '@angular/forms';
import { ApiService, ColaRabbit, ExchangeRabbit, BindingRabbit } from '../core/api.service';

@Component({
  selector: 'app-rabbit',
  standalone: true,
  imports: [CommonModule, FormsModule],
  template: `
    <header class="page-head">
      <div>
        <h1>Administración de RabbitMQ</h1>
        <p>Clúster de 2 nodos · exchanges direct y topic · 3 colas de negocio con su DLQ.</p>
      </div>
      <button class="btn btn-sm" (click)="recargar()">Refrescar</button>
    </header>

    <div class="alert alert-error" *ngIf="error">{{ error }}</div>
    <div class="alert alert-ok" *ngIf="mensaje">{{ mensaje }}</div>

    <section class="grid grid-3" style="margin-bottom:1.2rem">
      <div class="card kpi"><div class="label">Colas</div><div class="value">{{ colas.length }}</div></div>
      <div class="card kpi"><div class="label">Exchanges</div><div class="value">{{ exchanges.length }}</div></div>
      <div class="card kpi"><div class="label">Bindings</div><div class="value">{{ bindings.length }}</div></div>
    </section>

    <div class="grid grid-2">
      <!-- Colas -->
      <section class="card">
        <h2>Colas</h2>
        <p class="small">Las colas <span class="mono">*.dlq</span> reciben los mensajes rechazados (x-dead-letter-exchange).</p>
        <div class="scroll-x">
          <table style="margin-top:.6rem">
            <thead><tr><th>Cola</th><th>Mensajes</th><th>Consumidores</th><th>Estado</th><th></th></tr></thead>
            <tbody>
              <tr *ngFor="let q of colas">
                <td class="mono">{{ q.name }}</td>
                <td>
                  <span class="badge" [class.badge-warn]="(q.messages || 0) > 0">{{ q.messages ?? 0 }}</span>
                </td>
                <td>{{ q.consumers ?? 0 }}</td>
                <td><span class="badge badge-ok">{{ q.state || 'running' }}</span></td>
                <td><button class="btn btn-sm btn-danger" (click)="borrarCola(q.name)">Eliminar</button></td>
              </tr>
              <tr *ngIf="!colas.length"><td colspan="5" class="muted small">Sin colas declaradas.</td></tr>
            </tbody>
          </table>
        </div>
      </section>

      <!-- Crear cola -->
      <section class="card">
        <h2>Crear cola</h2>
        <p class="small">POST /api/rabbit/queues — cola durable con DLX opcional.</p>
        <form (ngSubmit)="crearCola()" style="margin-top:.9rem">
          <div class="field">
            <label for="cola">Nombre</label>
            <input id="cola" name="cola" [(ngModel)]="nuevaCola.name" placeholder="demo.cola" required>
          </div>
          <div class="field">
            <label for="dlx">Dead-letter exchange (opcional)</label>
            <input id="dlx" name="dlx" [(ngModel)]="nuevaCola.dlx" placeholder="pedidos.dlx">
          </div>
          <div class="field">
            <label for="dlrk">Routing key de error (opcional)</label>
            <input id="dlrk" name="dlrk" [(ngModel)]="nuevaCola.dlrk" placeholder="pedidos.error">
          </div>
          <button class="btn btn-primary" type="submit">Crear cola</button>
        </form>
      </section>
    </div>

    <div class="grid grid-2" style="margin-top:1.2rem">
      <!-- Exchanges -->
      <section class="card">
        <h2>Exchanges</h2>
        <table style="margin-top:.6rem">
          <thead><tr><th>Exchange</th><th>Tipo</th><th></th></tr></thead>
          <tbody>
            <tr *ngFor="let e of exchanges">
              <td class="mono">{{ e.name }}</td>
              <td><span class="badge badge-rabbit">{{ e.type }}</span></td>
              <td><button class="btn btn-sm btn-danger" (click)="borrarExchange(e.name)">Eliminar</button></td>
            </tr>
          </tbody>
        </table>

        <h3 style="margin-top:1.2rem">Crear exchange</h3>
        <form (ngSubmit)="crearExchange()" class="row" style="margin-top:.5rem; align-items:flex-end">
          <div class="field" style="flex:1; margin:0">
            <label for="ex">Nombre</label>
            <input id="ex" name="ex" [(ngModel)]="nuevoExchange.name" placeholder="demo.topic.exchange" required>
          </div>
          <div class="field" style="width:120px; margin:0">
            <label for="tipo">Tipo</label>
            <select id="tipo" name="tipo" [(ngModel)]="nuevoExchange.type">
              <option value="direct">direct</option>
              <option value="topic">topic</option>
              <option value="fanout">fanout</option>
              <option value="headers">headers</option>
            </select>
          </div>
          <button class="btn btn-primary" type="submit">Crear</button>
        </form>
      </section>

      <!-- Bindings -->
      <section class="card">
        <h2>Bindings</h2>
        <div class="scroll-x">
          <table style="margin-top:.6rem">
            <thead><tr><th>Exchange</th><th>Destino</th><th>Tipo</th><th>Routing key</th></tr></thead>
            <tbody>
              <tr *ngFor="let b of bindings">
                <td class="mono">{{ b.source }}</td>
                <td class="mono">{{ b.destination }}</td>
                <td><span class="badge">{{ b.destination_type }}</span></td>
                <td class="mono">{{ b.routing_key }}</td>
              </tr>
              <tr *ngIf="!bindings.length"><td colspan="4" class="muted small">Sin bindings.</td></tr>
            </tbody>
          </table>
        </div>

        <h3 style="margin-top:1.2rem">Crear binding</h3>
        <form (ngSubmit)="crearBinding()" style="margin-top:.5rem">
          <div class="row">
            <div class="field" style="flex:1">
              <label for="bex">Exchange</label>
              <input id="bex" name="bex" [(ngModel)]="nuevoBinding.exchange" placeholder="pedidos.topic.exchange" required>
            </div>
            <div class="field" style="flex:1">
              <label for="bdest">Cola destino</label>
              <input id="bdest" name="bdest" [(ngModel)]="nuevoBinding.destination" placeholder="pedidos.cola" required>
            </div>
          </div>
          <div class="field">
            <label for="brk">Routing key / patrón</label>
            <input id="brk" name="brk" [(ngModel)]="nuevoBinding.routingKey" placeholder="pedidos.#" required>
          </div>
          <button class="btn btn-primary" type="submit">Crear binding</button>
        </form>
      </section>
    </div>
  `,
  styles: [`
    .page-head { display: flex; justify-content: space-between; align-items: flex-start; gap: 1rem; margin-bottom: 1.2rem; flex-wrap: wrap; }
  `]
})
export class RabbitComponent implements OnInit {
  colas: ColaRabbit[] = [];
  exchanges: ExchangeRabbit[] = [];
  bindings: BindingRabbit[] = [];
  error = '';
  mensaje = '';

  nuevaCola = { name: '', dlx: '', dlrk: '' };
  nuevoExchange = { name: '', type: 'topic' };
  nuevoBinding = { exchange: '', destination: '', routingKey: '' };

  constructor(private api: ApiService, private cdr: ChangeDetectorRef) {}

  ngOnInit(): void {
    this.recargar();
  }

  recargar(): void {
    this.api.listarColas().subscribe({
      next: (c) => { this.colas = c; this.error = ''; this.cdr.detectChanges(); },
      error: () => { this.error = 'No se pudo conectar con rabbit-admin-service (8082).'; this.cdr.detectChanges(); }
    });
    this.api.listarExchanges().subscribe({
      next: (e) => { this.exchanges = e.filter((x) => !x.name.startsWith('amq.')); this.cdr.detectChanges(); },
      error: () => {}
    });
    this.api.listarBindings().subscribe({
      next: (b) => { this.bindings = b.filter((x) => !x.source.startsWith('amq.')); this.cdr.detectChanges(); },
      error: () => {}
    });
  }

  crearCola(): void {
    const args: Record<string, unknown> = {};
    if (this.nuevaCola.dlx) {
      args['x-dead-letter-exchange'] = this.nuevaCola.dlx;
      args['x-dead-letter-routing-key'] = this.nuevaCola.dlrk || 'error';
    }
    this.api.crearCola({ name: this.nuevaCola.name, durable: true, arguments: args }).subscribe({
      next: () => {
        this.mensaje = `Cola ${this.nuevaCola.name} creada.`;
        this.nuevaCola = { name: '', dlx: '', dlrk: '' };
        this.recargar();
      },
      error: (err) => { this.error = err?.error?.mensaje ?? 'No se pudo crear la cola.'; this.cdr.detectChanges(); }
    });
  }

  borrarCola(name: string): void {
    if (!confirm(`¿Eliminar la cola ${name}?`)) return;
    this.api.eliminarCola(name).subscribe({
      next: () => { this.mensaje = `Cola ${name} eliminada.`; this.recargar(); },
      error: (err) => { this.error = err?.error?.mensaje ?? 'No se pudo eliminar la cola.'; this.cdr.detectChanges(); }
    });
  }

  crearExchange(): void {
    this.api.crearExchange({ ...this.nuevoExchange, durable: true }).subscribe({
      next: () => {
        this.mensaje = `Exchange ${this.nuevoExchange.name} (${this.nuevoExchange.type}) creado.`;
        this.nuevoExchange = { name: '', type: 'topic' };
        this.recargar();
      },
      error: (err) => { this.error = err?.error?.mensaje ?? 'No se pudo crear el exchange.'; this.cdr.detectChanges(); }
    });
  }

  borrarExchange(name: string): void {
    if (!confirm(`¿Eliminar el exchange ${name}?`)) return;
    this.api.eliminarExchange(name).subscribe({
      next: () => { this.mensaje = `Exchange ${name} eliminado.`; this.recargar(); },
      error: (err) => { this.error = err?.error?.mensaje ?? 'No se pudo eliminar el exchange.'; this.cdr.detectChanges(); }
    });
  }

  crearBinding(): void {
    this.api.crearBinding({ ...this.nuevoBinding, destinationType: 'QUEUE' }).subscribe({
      next: () => {
        this.mensaje = `Binding ${this.nuevoBinding.exchange} → ${this.nuevoBinding.destination} (${this.nuevoBinding.routingKey}) creado.`;
        this.nuevoBinding = { exchange: '', destination: '', routingKey: '' };
        this.recargar();
      },
      error: (err) => { this.error = err?.error?.mensaje ?? 'No se pudo crear el binding.'; this.cdr.detectChanges(); }
    });
  }
}
