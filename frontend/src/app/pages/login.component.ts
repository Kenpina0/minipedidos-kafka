import { Component } from '@angular/core';
import { CommonModule } from '@angular/common';
import { FormsModule } from '@angular/forms';
import { Router } from '@angular/router';
import { AuthService } from '../core/auth.service';

@Component({
  selector: 'app-login',
  standalone: true,
  imports: [CommonModule, FormsModule],
  template: `
    <div class="login-wrap">
      <div class="login-card card">
        <div class="head">
          <div class="logo">MP</div>
          <h1>MiniPedidos</h1>
          <p class="muted">Plataforma de pedidos en tiempo real · Kafka + RabbitMQ</p>
        </div>

        <div class="alert alert-error" *ngIf="error">{{ error }}</div>

        <form (ngSubmit)="entrar()">
          <div class="field">
            <label for="usuario">Usuario</label>
            <input id="usuario" name="usuario" [(ngModel)]="usuario" autocomplete="username" placeholder="estudiante" required>
          </div>
          <div class="field">
            <label for="clave">Contraseña</label>
            <input id="clave" name="clave" type="password" [(ngModel)]="clave" autocomplete="current-password" placeholder="••••••••" required>
          </div>
          <button class="btn btn-primary full" type="submit" [disabled]="cargando">
            {{ cargando ? 'Autenticando…' : 'Iniciar sesión' }}
          </button>
        </form>

        <div class="hint">
          <strong>Credenciales de demo:</strong> estudiante / minipedidos<br>
          <span class="small">Keycloak 25 emite un JWT RS256 (sub, roles, iss, iat, exp) validado contra JWKS y adjunto a cada llamada.</span>
        </div>
      </div>

      <div class="side-info">
        <h2>Arquitectura del sistema</h2>
        <ul>
          <li><span class="dot k"></span> <strong>Kafka</strong> — 3 brokers + 3 Zookeeper, 2 tópicos × 3 particiones × 3 réplicas</li>
          <li><span class="dot r"></span> <strong>RabbitMQ</strong> — clúster de 2 nodos, 3 colas con DLQ, exchanges direct y topic</li>
          <li><span class="dot j"></span> <strong>Spring Boot</strong> — pedidos-service (JPA/PostgreSQL), kafka-admin-service, rabbit-admin-service</li>
          <li><span class="dot a"></span> <strong>Angular</strong> — este panel, protegido con JWT</li>
        </ul>
      </div>
    </div>
  `,
  styles: [`
    .login-wrap {
      min-height: 100vh; display: grid; grid-template-columns: 420px 1fr;
      align-items: center; gap: 4rem; padding: 2rem 6vw;
    }
    .login-card { padding: 2rem; }
    .head { text-align: center; margin-bottom: 1.4rem; }
    .logo {
      width: 56px; height: 56px; margin: 0 auto .8rem; border-radius: 16px;
      background: linear-gradient(135deg, #38bdf8, #2563eb);
      display: grid; place-items: center; font-weight: 800; color: #04121f; font-size: 1.2rem;
      box-shadow: 0 10px 26px rgba(56,189,248,.4);
    }
    .full { width: 100%; justify-content: center; margin-top: .4rem; }
    .hint {
      margin-top: 1.3rem; padding-top: 1.1rem; border-top: 1px solid var(--border);
      font-size: .82rem; color: var(--muted); line-height: 1.6;
    }
    .side-info h2 { margin-bottom: 1rem; }
    .side-info ul { list-style: none; padding: 0; display: grid; gap: .9rem; }
    .side-info li { display: flex; gap: .6rem; color: var(--muted); font-size: .92rem; line-height: 1.5; }
    .side-info strong { color: var(--text); }
    .dot { width: 10px; height: 10px; border-radius: 50%; margin-top: .45rem; flex: 0 0 auto; }
    .dot.k { background: var(--kafka); }
    .dot.r { background: var(--rabbit); }
    .dot.j { background: var(--success); }
    .dot.a { background: var(--warning); }
    @media (max-width: 900px) { .login-wrap { grid-template-columns: 1fr; gap: 2rem; } .side-info { display: none; } }
  `]
})
export class LoginComponent {
  usuario = 'estudiante';
  clave = 'minipedidos';
  cargando = false;
  error = '';

  constructor(private auth: AuthService, private router: Router) {}

  entrar(): void {
    this.error = '';
    this.cargando = true;
    this.auth.login(this.usuario, this.clave).subscribe({
      next: () => {
        this.cargando = false;
        this.router.navigate(['/dashboard']);
      },
      error: (err) => {
        this.cargando = false;
        this.error = err?.error?.mensaje ?? 'No fue posible autenticarse. Verifica las credenciales.';
      }
    });
  }
}
