import { Observable, defer, firstValueFrom, from, switchMap, timeout } from 'rxjs';
import { HttpClient } from '@angular/common/http';
import { Service, inject } from '@angular/core';
import { API_BASE_URL, apiUrl } from '../http/api-config';
import { LoginRequest, LoginResponse, RolVistaPrevia } from '../models/auth-api';

@Service()
export class AuthApi {
  private readonly http = inject(HttpClient);
  private readonly base = inject(API_BASE_URL);

  login(request: LoginRequest) {
    return this.exclusive(() =>
      this.csrf().pipe(
        switchMap(() => this.http.post<LoginResponse>(apiUrl(this.base, 'auth/login'), request)),
      ),
    );
  }

  csrf() {
    return this.http.get<void>(apiUrl(this.base, 'auth/csrf'));
  }
  previewRoles() {
    return this.http.get<RolVistaPrevia[]>(apiUrl(this.base, 'auth/preview/roles'));
  }

  preview(cambio: { rolId: number; sucursalId: number | null } | null) {
    return this.exclusive(() =>
      this.csrf().pipe(
        switchMap(() =>
          this.http.post<void>(
            apiUrl(this.base, cambio ? 'auth/preview/switch' : 'auth/preview/exit'),
            cambio ?? {},
          ),
        ),
      ),
    );
  }
  logout() {
    return this.exclusive(() =>
      this.csrf().pipe(
        switchMap(() => this.http.post<void>(apiUrl(this.base, 'auth/logout'), {})),
        timeout({ first: 15_000 }),
      ),
    );
  }

  private exclusive<T>(operation: () => Observable<T>): Observable<T> {
    // Serializa cambios de cookies HttpOnly entre pestanas cuando el navegador lo permite.
    const locks = globalThis.navigator?.locks;
    return locks
      ? defer(() => from(locks.request('ffdl-auth', () => firstValueFrom(operation()))))
      : defer(operation);
  }

  me() {
    return this.http.get<LoginResponse>(apiUrl(this.base, 'auth/me'));
  }
}
