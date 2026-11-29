import { Injectable, signal } from '@angular/core';
import { HttpClient } from '@angular/common/http';
import { tap } from 'rxjs/operators';
import { Observable } from 'rxjs';

export interface TokenResponse {
  access_token: string;
  token_type: string;
  expires_in: number;
  roles: string[];
}

interface JwtPayload {
  sub?: string;
  roles?: string[];
  iss?: string;
  iat?: number;
  exp?: number;
}

const STORAGE_KEY = 'minipedidos.jwt';

/**
 * Servicio de autenticación.
 * En producción el token lo emite el IDaaS (OAuth2/OIDC); aquí apuntamos al
 * endpoint /api/auth/token del backend, que firma un JWT HS256 con el mismo
 * formato de claims (sub, roles, iss, iat, exp) que validará el JwtAuthFilter.
 */
@Injectable({ providedIn: 'root' })
export class AuthService {
  readonly token = signal<string | null>(localStorage.getItem(STORAGE_KEY));
  readonly usuario = signal<string | null>(null);
  readonly roles = signal<string[]>([]);

  constructor(private http: HttpClient) {
    const t = this.token();
    if (t) this.cargarClaims(t);
  }

  login(username: string, password: string): Observable<TokenResponse> {
    return this.http.post<TokenResponse>('/api/auth/token', { username, password }).pipe(
      tap((res) => {
        localStorage.setItem(STORAGE_KEY, res.access_token);
        this.token.set(res.access_token);
        this.cargarClaims(res.access_token);
      })
    );
  }

  logout(): void {
    localStorage.removeItem(STORAGE_KEY);
    this.token.set(null);
    this.usuario.set(null);
    this.roles.set([]);
  }

  isAuthenticated(): boolean {
    const t = this.token();
    if (!t) return false;
    try {
      const payload = this.decodificar(t);
      if (payload.exp && payload.exp * 1000 < Date.now()) {
        this.logout();
        return false;
      }
      return true;
    } catch {
      return false;
    }
  }

  private cargarClaims(token: string): void {
    try {
      const payload = this.decodificar(token);
      this.usuario.set(payload.sub ?? 'desconocido');
      this.roles.set(payload.roles ?? []);
    } catch {
      this.usuario.set(null);
      this.roles.set([]);
    }
  }

  private decodificar(token: string): JwtPayload {
    const parte = token.split('.')[1];
    const json = decodeURIComponent(
      atob(parte.replace(/-/g, '+').replace(/_/g, '/'))
        .split('')
        .map((c) => '%' + ('00' + c.charCodeAt(0).toString(16)).slice(-2))
        .join('')
    );
    return JSON.parse(json) as JwtPayload;
  }
}
