import { HttpClient } from '@angular/common/http';
import { computed, inject, Injectable, signal } from '@angular/core';
import { tap } from 'rxjs';
import { environment } from '../../environments/environment';
import { AuthResponse } from '../models/auth.model';

const AUTH_KEY = 'commerce_auth_v1';

@Injectable({ providedIn: 'root' })
export class AuthService {
  private readonly http = inject(HttpClient);
  private readonly session = signal<AuthResponse | null>(this.readSession());

  readonly token = computed(() => this.session()?.token ?? null);
  readonly email = computed(() => this.session()?.email ?? null);
  readonly role = computed(() => this.session()?.role ?? null);
  readonly isAuthenticated = computed(() => Boolean(this.token()));
  readonly isAdmin = computed(() => this.role() === 'ADMIN');

  login(email: string, password: string) {
    return this.http
      .post<AuthResponse>(`${environment.apiBaseUrl}/auth/login`, { email, password })
      .pipe(tap((res) => this.persist(res)));
  }

  register(email: string, password: string) {
    return this.http
      .post<AuthResponse>(`${environment.apiBaseUrl}/auth/register`, { email, password })
      .pipe(tap((res) => this.persist(res)));
  }

  acceptAuthResponse(res: AuthResponse): void {
    this.persist(res);
  }

  logout(): void {
    localStorage.removeItem(AUTH_KEY);
    this.session.set(null);
  }

  private persist(res: AuthResponse): void {
    localStorage.setItem(AUTH_KEY, JSON.stringify(res));
    this.session.set(res);
  }

  private readSession(): AuthResponse | null {
    try {
      const raw = localStorage.getItem(AUTH_KEY);
      return raw ? (JSON.parse(raw) as AuthResponse) : null;
    } catch {
      return null;
    }
  }
}