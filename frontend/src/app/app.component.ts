import { Component, computed } from '@angular/core';
import { CommonModule } from '@angular/common';
import { RouterLink, RouterLinkActive, RouterOutlet, Router } from '@angular/router';
import { AuthService } from './core/auth.service';

@Component({
  selector: 'app-root',
  standalone: true,
  imports: [CommonModule, RouterOutlet, RouterLink, RouterLinkActive],
  template: `
    <div class="shell" [class.solo]="!auth.isAuthenticated()">
      <aside class="sidebar" *ngIf="auth.isAuthenticated()">
        <div class="brand">
          <div class="logo">MP</div>
          <div>
            <div class="brand-name">MiniPedidos</div>
            <div class="brand-sub">Streaming · DSY1107</div>
          </div>
        </div>

        <nav>
          <a routerLink="/dashboard" routerLinkActive="active">
            <span class="ico">📦</span> Pedidos
          </a>
          <a routerLink="/kafka" routerLinkActive="active">
            <span class="ico">🟦</span> Kafka
          </a>
          <a routerLink="/rabbit" routerLinkActive="active">
            <span class="ico">🟧</span> RabbitMQ
          </a>
        </nav>

        <div class="side-foot">
          <div class="user">
            <div class="avatar">{{ inicial() }}</div>
            <div>
              <div class="user-name">{{ auth.usuario() || 'usuario' }}</div>
              <div class="user-role">{{ rolesTexto() }}</div>
            </div>
          </div>
          <button class="btn btn-sm" (click)="salir()">Cerrar sesión</button>
        </div>
      </aside>

      <main class="content">
        <router-outlet></router-outlet>
      </main>
    </div>
  `,
  styles: [`
    .shell { display: grid; grid-template-columns: 250px 1fr; min-height: 100vh; }
    .shell.solo { grid-template-columns: 1fr; }
    .sidebar {
      background: linear-gradient(180deg, #0e1729 0%, #0a1120 100%);
      border-right: 1px solid var(--border);
      padding: 1.4rem 1rem;
      display: flex; flex-direction: column; gap: 1.6rem;
      position: sticky; top: 0; height: 100vh;
    }
    .brand { display: flex; gap: .7rem; align-items: center; padding: 0 .3rem; }
    .logo {
      width: 42px; height: 42px; border-radius: 12px;
      background: linear-gradient(135deg, #38bdf8, #2563eb);
      display: grid; place-items: center; font-weight: 800; color: #04121f;
      box-shadow: 0 6px 18px rgba(56,189,248,.35);
    }
    .brand-name { font-weight: 750; font-size: 1.02rem; }
    .brand-sub { font-size: .7rem; color: var(--muted); letter-spacing: .05em; }
    nav { display: flex; flex-direction: column; gap: .25rem; }
    nav a {
      display: flex; align-items: center; gap: .65rem;
      padding: .65rem .8rem; border-radius: 10px;
      color: var(--muted); font-weight: 600; font-size: .9rem;
      border: 1px solid transparent;
    }
    nav a:hover { background: rgba(56,189,248,.06); color: var(--text); }
    nav a.active {
      background: rgba(56,189,248,.12); color: var(--primary);
      border-color: rgba(56,189,248,.3);
    }
    .ico { font-size: 1rem; }
    .side-foot { margin-top: auto; display: flex; flex-direction: column; gap: .7rem; }
    .user { display: flex; gap: .6rem; align-items: center; }
    .avatar {
      width: 34px; height: 34px; border-radius: 50%;
      background: var(--surface-2); border: 1px solid var(--border);
      display: grid; place-items: center; font-weight: 700; color: var(--primary);
    }
    .user-name { font-size: .85rem; font-weight: 650; }
    .user-role { font-size: .7rem; color: var(--muted); }
    .content { padding: 1.8rem 2rem 3rem; max-width: 1500px; }
    @media (max-width: 900px) {
      .shell { grid-template-columns: 1fr; }
      .sidebar { position: static; height: auto; flex-direction: row; flex-wrap: wrap; }
      .side-foot { margin: 0; }
    }
  `]
})
export class AppComponent {
  constructor(public auth: AuthService, private router: Router) {}

  inicial = computed(() => (this.auth.usuario() ?? 'U').charAt(0).toUpperCase());
  rolesTexto = computed(() => (this.auth.roles().length ? this.auth.roles().join(', ') : 'sin roles'));

  salir(): void {
    this.auth.logout();
    this.router.navigate(['/login']);
  }
}
