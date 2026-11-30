import { Injectable, signal } from '@angular/core';
import { HttpClient, HttpHeaders } from '@angular/common/http';
import { catchError, tap, throwError } from 'rxjs';
import { Observable } from 'rxjs';
import { IDAAS } from './idaas.config';

export interface TokenResponse {
  access_token: string;
  token_type?: string;
  expires_in?: number;
  roles?: string[];
}

interface JwtPayload {
  sub?: string;
  preferred_username?: string;
  roles?: string[];
  realm_access?: { roles?: string[] };
  iss?: string;
  iat?: number;
  exp?: number;
}

const STORAGE_KEY = 'minipedidos.jwt';

/**
 * Servicio de autenticacion.
 *
 * Flujo principal: obtiene un JWT real desde Keycloak (IDaaS) y lo guarda para
 * que el interceptor lo adjunte a cada llamada al backend. Si Keycloak no esta
 * disponible (por ejemplo, en una demo sin Docker), cae de forma controlada al
 * endpoint HS256 de respaldo del backend.
 */
@Injectable({ providedIn: 'root' })
export class AuthService {
  readonly token = signal<string | null>(localStorage.getItem(STORAGE_KEY));
  readonly usuario = signal<string | null>(null);
  readonly roles = signal<string[]>([]);
  readonly modo = signal<'IDaaS' | 'DEMO' | null>(null);

  constructor(private http: HttpClient) {
    const t = this.token();
    if (t) this.cargarClaims(t);
  }

  login(username: string, password: string): Observable<TokenResponse> {
    if (!IDAAS.enabled) {
      return this.loginDemo(username, password);
    }
    return this.loginKeycloak(username, password);
  }

  private loginKeycloak(username: string, password: string): Observable<TokenResponse> {
    const body = new URLSearchParams({
      grant_type: 'password',
      client_id: IDAAS.clientId,
      username,
      password
    }).toString();

    const headers = new HttpHeaders({
      'Content-Type': 'application/x-www-form-urlencoded'
    });

    return this.http.post<TokenResponse>(IDAAS.tokenUrl, body, { headers }).pipe(
      tap((res) => {
        this.guardarToken(res.access_token, 'IDaaS');
      }),
      catchError((err) => {
        // Solo se usa el fallback si el IDaaS no responde (red/CORS/404).
        // Un 401 significa credenciales invalidas y debe mostrarse al usuario.
        if (err.status === 0 || err.status === 404 || err.status === 502 || err.status === 503) {
          console.warn('Keycloak no disponible, usando token de demo HS256');
          return this.loginDemo(username, password);
        }
        return throwError(() => err);
      })
    );
  }

  private loginDemo(username: string, password: string): Observable<TokenResponse> {
    return this.http.post<TokenResponse>(IDAAS.demoTokenUrl, { username, password }).pipe(
      tap((res) => {
        this.guardarToken(res.access_token, 'DEMO');
      })
    );
  }

  private guardarToken(token: string, modo: 'IDaaS' | 'DEMO'): void {
    localStorage.setItem(STORAGE_KEY, token);
    this.token.set(token);
    this.modo.set(modo);
    this.cargarClaims(token);
  }

  logout(): void {
    localStorage.removeItem(STORAGE_KEY);
    this.token.set(null);
    this.usuario.set(null);
    this.roles.set([]);
    this.modo.set(null);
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
      this.usuario.set(payload.preferred_username ?? payload.sub ?? 'desconocido');
      this.roles.set(payload.roles ?? payload.realm_access?.roles ?? []);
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
