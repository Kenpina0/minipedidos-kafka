import { Component, OnInit, ChangeDetectorRef } from '@angular/core';
import { CommonModule } from '@angular/common';
import { FormsModule } from '@angular/forms';
import { ApiService, TopicoInfo, GrupoInfo, ConsumerLag } from '../core/api.service';

@Component({
  selector: 'app-kafka',
  standalone: true,
  imports: [CommonModule, FormsModule],
  template: `
    <header class="page-head">
      <div>
        <h1>Administración de Kafka</h1>
        <p>Clúster de 3 brokers + 3 Zookeeper · tópicos, particiones, réplicas, ISR, consumer groups y lag.</p>
      </div>
      <button class="btn btn-sm" (click)="recargar()">Refrescar</button>
    </header>

    <div class="alert alert-error" *ngIf="error">{{ error }}</div>
    <div class="alert alert-ok" *ngIf="mensaje">{{ mensaje }}</div>

    <!-- Tópicos -->
    <section class="card" style="margin-bottom:1.2rem">
      <div class="row" style="margin-bottom:.8rem">
        <h2 style="margin:0">Tópicos</h2>
        <div class="spacer"></div>
        <span class="badge">{{ topicos.length }} tópicos</span>
      </div>

      <div class="scroll-x">
        <table>
          <thead>
            <tr><th>Tópico</th><th>Particiones</th><th>Mensajes</th><th>Detalle (líder / réplicas / ISR)</th><th>Config clave</th><th></th></tr>
          </thead>
          <tbody>
            <tr *ngFor="let t of topicos">
              <td>
                <strong class="mono">{{ t.name }}</strong>
                <div><span class="badge badge-warn" *ngIf="t.internal">interno</span></div>
              </td>
              <td class="mono">{{ t.partitionCount }}</td>
              <td class="mono">
                <b [style.color]="(t.messageCount || 0) > 0 ? 'var(--kafka)' : 'var(--muted)'">
                  {{ t.messageCount !== undefined && t.messageCount >= 0 ? t.messageCount : '—' }}
                </b>
              </td>
              <td>
                <div class="parts">
                  <div class="part" *ngFor="let p of t.partitions">
                    <span class="pname">P{{ p.partition }}</span>
                    <span class="small">líder <b>{{ p.leader }}</b></span>
                    <span class="small muted">réplicas [{{ p.replicas.join(',') }}]</span>
                    <span class="small" [class.badge-ok]="p.isr.length === p.replicas.length" [class.badge-danger]="p.isr.length < p.replicas.length">
                      ISR {{ p.isr.length }}/{{ p.replicas.length }}
                    </span>
                  </div>
                </div>
              </td>
              <td class="small mono">
                <div>retention.ms: {{ t.configs['retention.ms'] || '—' }}</div>
                <div>cleanup.policy: {{ t.configs['cleanup.policy'] || '—' }}</div>
                <div>min.insync.replicas: {{ t.configs['min.insync.replicas'] || '—' }}</div>
              </td>
              <td>
                <button class="btn btn-sm" *ngIf="!t.internal" (click)="retener(t.name)">Retención 48 h</button>
                <button class="btn btn-sm btn-danger" *ngIf="!t.internal" (click)="borrar(t.name)">Eliminar</button>
              </td>
            </tr>
          </tbody>
        </table>
      </div>
    </section>

    <div class="grid grid-2">
      <!-- Crear tópico -->
      <section class="card">
        <h2>Crear tópico</h2>
        <p class="small">POST /api/kafka/topics — particiones, factor de réplica y configuraciones.</p>
        <form (ngSubmit)="crearTopico()" style="margin-top:.9rem">
          <div class="field">
            <label for="nombre">Nombre</label>
            <input id="nombre" name="nombre" [(ngModel)]="nuevo.name" placeholder="pedidos-auditoria" required>
          </div>
          <div class="row">
            <div class="field" style="flex:1">
              <label for="part">Particiones</label>
              <input id="part" name="part" type="number" min="1" [(ngModel)]="nuevo.partitions">
            </div>
            <div class="field" style="flex:1">
              <label for="rf">Réplicas</label>
              <input id="rf" name="rf" type="number" min="1" [(ngModel)]="nuevo.replicationFactor">
            </div>
          </div>
          <div class="field">
            <label for="pol">cleanup.policy</label>
            <select id="pol" name="pol" [(ngModel)]="nuevo.policy">
              <option value="delete">delete</option>
              <option value="compact">compact</option>
            </select>
          </div>
          <button class="btn btn-primary" type="submit">Crear tópico</button>
        </form>
      </section>

      <!-- Grupos -->
      <section class="card">
        <h2>Consumer groups</h2>
        <p class="small">Equilibrio de carga y reparto de particiones entre instancias del mismo grupo.</p>
        <table style="margin-top:.7rem">
          <thead><tr><th>Grupo</th><th>Estado</th><th>Miembros</th><th></th></tr></thead>
          <tbody>
            <tr *ngFor="let g of grupos">
              <td class="mono">{{ g.groupId }}</td>
              <td><span class="badge badge-ok">{{ g.state }}</span></td>
              <td>{{ g.memberCount }}</td>
              <td><button class="btn btn-sm" (click)="verLag(g.groupId)">Ver lag</button></td>
            </tr>
          </tbody>
        </table>
      </section>
    </div>

    <!-- Lag -->
    <section class="card" *ngIf="lag" style="margin-top:1.2rem">
      <div class="row" style="margin-bottom:.6rem">
        <h2 style="margin:0">Lag · {{ lag.groupId }}</h2>
        <div class="spacer"></div>
        <span class="badge" [class.badge-ok]="lag.totalLag === 0" [class.badge-warn]="lag.totalLag > 0">
          lag total: {{ lag.totalLag }}
        </span>
      </div>
      <p class="small">Diferencia entre el último offset producido (log-end) y el último confirmado por el grupo. Un lag creciente sostenido = consumidores más lentos que los productores.</p>
      <div class="scroll-x">
        <table style="margin-top:.6rem">
          <thead><tr><th>Tópico</th><th>Partición</th><th>Committed</th><th>Log-end</th><th>Lag</th></tr></thead>
          <tbody>
            <tr *ngFor="let p of lag.partitions">
              <td class="mono">{{ p.topic }}</td>
              <td>P{{ p.partition }}</td>
              <td class="mono">{{ p.committedOffset }}</td>
              <td class="mono">{{ p.logEndOffset }}</td>
              <td><span class="badge" [class.badge-ok]="p.lag === 0" [class.badge-warn]="p.lag > 0">{{ p.lag }}</span></td>
            </tr>
          </tbody>
        </table>
      </div>
    </section>
  `,
  styles: [`
    .page-head { display: flex; justify-content: space-between; align-items: flex-start; gap: 1rem; margin-bottom: 1.2rem; flex-wrap: wrap; }
    .parts { display: flex; flex-direction: column; gap: .25rem; }
    .part { display: flex; gap: .5rem; align-items: center; flex-wrap: wrap; }
    .pname { font-family: monospace; font-weight: 700; color: var(--primary); min-width: 28px; }
  `]
})
export class KafkaComponent implements OnInit {
  topicos: TopicoInfo[] = [];
  grupos: GrupoInfo[] = [];
  lag: ConsumerLag | null = null;
  error = '';
  mensaje = '';
  nuevo = { name: '', partitions: 3, replicationFactor: 3, policy: 'delete' };

  constructor(private api: ApiService, private cdr: ChangeDetectorRef) {}

  ngOnInit(): void {
    this.recargar();
  }

  recargar(): void {
    this.api.listarTopicos().subscribe({
      next: (t) => { this.topicos = t; this.error = ''; this.cdr.detectChanges(); },
      error: () => { this.error = 'No se pudo conectar con kafka-admin-service (8081).'; this.cdr.detectChanges(); }
    });
    this.api.listarGrupos().subscribe({
      next: (g) => { this.grupos = g; this.cdr.detectChanges(); },
      error: () => {}
    });
  }

  crearTopico(): void {
    const configs: Record<string, string> = {
      'cleanup.policy': this.nuevo.policy,
      'retention.ms': '604800000',
      'min.insync.replicas': '2'
    };
    this.api.crearTopico({
      name: this.nuevo.name,
      partitions: this.nuevo.partitions,
      replicationFactor: this.nuevo.replicationFactor,
      configs
    }).subscribe({
      next: () => {
        this.mensaje = `Tópico ${this.nuevo.name} creado con ${this.nuevo.partitions} particiones y RF ${this.nuevo.replicationFactor}.`;
        this.nuevo = { name: '', partitions: 3, replicationFactor: 3, policy: 'delete' };
        this.recargar();
      },
      error: (err) => { this.error = err?.error?.mensaje ?? 'No se pudo crear el tópico.'; this.cdr.detectChanges(); }
    });
  }

  borrar(name: string): void {
    if (!confirm(`¿Eliminar el tópico ${name}?`)) return;
    this.api.eliminarTopico(name).subscribe({
      next: () => { this.mensaje = `Tópico ${name} eliminado.`; this.recargar(); },
      error: (err) => { this.error = err?.error?.mensaje ?? 'No se pudo eliminar.'; this.cdr.detectChanges(); }
    });
  }

  retener(name: string): void {
    this.api.modificarConfig(name, { 'retention.ms': '172800000' }).subscribe({
      next: () => { this.mensaje = `retention.ms=172800000 (48 h) aplicado a ${name}.`; this.recargar(); },
      error: (err) => { this.error = err?.error?.mensaje ?? 'No se pudo modificar la configuración.'; this.cdr.detectChanges(); }
    });
  }

  verLag(groupId: string): void {
    this.api.lagDeGrupo(groupId).subscribe({
      next: (l) => { this.lag = l; this.cdr.detectChanges(); },
      error: () => { this.error = 'No se pudo calcular el lag del grupo.'; this.cdr.detectChanges(); }
    });
  }
}
