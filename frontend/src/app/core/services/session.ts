import { DestroyRef, Service, computed, inject, signal } from '@angular/core';
import { Router } from '@angular/router';
import {
  Observable,
  Subject,
  catchError,
  defaultIfEmpty,
  defer,
  finalize,
  of,
  shareReplay,
  switchMap,
  takeUntil,
  tap,
  throwError,
} from 'rxjs';
import { LoginRequest, LoginResponse, UsuarioAutenticadoDto } from '../models/auth-api';
import { Entity, Profile } from '../models/prototype';
import { AuthApi } from './auth-api';
import { ApiError } from '../http/api-error';
import { globalScope, permittedDestination, readRecords, writeEntity } from './permissions';
import { SucursalApi } from './sucursal-api';

const anonymous: Profile = { id: 0, nombre: '', rol: '', sucursalId: null };

@Service()
export class Session {
  private readonly api = inject(AuthApi);
  private readonly branches = inject(SucursalApi);
  private readonly router = inject(Router);
  private readonly identity = signal<UsuarioAutenticadoDto | null>(null);
  private readonly branchName = signal<string | null>(null);
  private readonly deadline = signal(0);
  private readonly cancel = new Subject<void>();
  private timer?: ReturnType<typeof setTimeout>;
  private generation = 0;
  private initialized = false;
  private logoutRunning = false;
  private restoration?: Observable<boolean>;
  private readonly channel =
    typeof BroadcastChannel === 'undefined' ? undefined : new BroadcastChannel('ffdl-auth');
  readonly connectionError = signal('');
  readonly logoutPending = signal(false);
  readonly recovering = signal(false);
  readonly user = this.identity.asReadonly();
  // Compatibility view for mock modules; anonymous has no privileges.
  readonly profile = computed<Profile>(() => this.user() ?? anonymous);
  readonly authenticated = computed(() => !!this.user() && Date.now() < this.deadline());
  readonly admin = computed(() => this.authenticated() && this.profile().rol === 'Admin');
  readonly global = computed(() => this.authenticated() && globalScope(this.profile()));
  readonly reader = computed(() => this.authenticated() && readRecords(this.profile()));
  readonly editor = computed(() => this.authenticated() && writeEntity(this.profile(), 'casos'));
  readonly branchLabel = computed(() => {
    const id = this.user()?.sucursalId;
    return id != null
      ? (this.branchName() ?? `Sucursal ${id}`)
      : this.global()
        ? 'Alcance global'
        : 'Sin sucursal asignada';
  });

  constructor() {
    try {
      this.logoutPending.set(sessionStorage.getItem('ffdl-logout-pending') === '1');
    } catch {
      /* Almacenamiento no disponible. */
    }
    if (this.channel)
      this.channel.onmessage = (event: MessageEvent<unknown>) => {
        if (event.data === 'logout' || event.data === 'expired') {
          this.clear();
          this.initialized = true;
          this.pending(event.data === 'logout');
          void this.router.navigate(['/login'], { replaceUrl: true });
        }
        if (event.data === 'logout-complete') {
          this.pending(false);
          this.connectionError.set('');
        }
        if (event.data === 'changed') {
          this.clear();
          this.initialized = false;
          this.restore().subscribe({ error: () => undefined });
        }
      };
    inject(DestroyRef).onDestroy(() => {
      this.channel?.close();
      this.clear();
      this.cancel.complete();
    });
  }

  valid(): boolean {
    if (this.deadline() && Date.now() >= this.deadline()) this.logout('expired');
    return this.authenticated();
  }

  tokenExpired(): boolean {
    return !!this.deadline() && Date.now() >= this.deadline();
  }

  revision(): number {
    return this.generation;
  }

  restore(): Observable<boolean> {
    if (this.valid()) return of(true);
    if (this.logoutPending()) {
      this.retryLogout();
      return of(false);
    }
    if (this.initialized) return of(false);
    if (this.restoration) return this.restoration;
    const generation = this.generation;
    this.recovering.set(true);
    this.restoration = this.api.me().pipe(
      tap((response) => {
        if (generation === this.generation) this.accept(response);
      }),
      switchMap(() => of(this.valid())),
      catchError((error: unknown) => {
        if (generation === this.generation) {
          this.clear(false);
          this.initialized = error instanceof ApiError && error.status === 401;
          if (!this.initialized)
            this.connectionError.set(
              'No se pudo recuperar la sesi?n. Compruebe la conexi?n e intente nuevamente.',
            );
        }
        return of(false);
      }),
      takeUntil(this.cancel),
      defaultIfEmpty(false),
      finalize(() => {
        if (generation === this.generation) {
          this.recovering.set(false);
          this.restoration = undefined;
        }
      }),
      shareReplay({ bufferSize: 1, refCount: false }),
    );
    return this.restoration;
  }

  login(request: LoginRequest) {
    return defer(() => {
      if (this.logoutPending()) return throwError(() => new Error('Cierre de sesi?n pendiente.'));
      this.clear();
      const generation = this.generation;
      return this.api.login(request).pipe(
        switchMap(() => this.api.me()),
        tap((response) => {
          if (generation !== this.generation) throw new Error('Autenticaci?n cancelada.');
          this.accept(response);
          this.channel?.postMessage('changed');
        }),
        catchError((error: unknown) => {
          if (generation === this.generation) this.clear(false);
          return throwError(() => error);
        }),
        takeUntil(this.cancel),
      );
    });
  }

  private accept(response: LoginResponse): void {
    const until = Date.parse(response.expiresAt);
    if (!Number.isFinite(until) || until <= Date.now()) throw new Error('Sesi?n vencida.');
    this.initialized = true;
    this.connectionError.set('');
    this.deadline.set(until);
    this.identity.set(response.usuario);
    clearTimeout(this.timer);
    this.timer = setTimeout(() => this.logout('expired'), Math.min(until - Date.now(), 2147483647));
    const id = response.usuario.sucursalId;
    const generation = this.generation;
    if (id !== null)
      this.branches
        .get(id)
        .pipe(takeUntil(this.cancel))
        .subscribe({
          next: (branch) => {
            if (generation === this.generation) this.branchName.set(branch.nombre);
          },
          error: () => undefined,
        });
  }

  canWrite(entity: Entity, creating = false): boolean {
    return this.authenticated() && writeEntity(this.profile(), entity, creating);
  }

  canVisit(url: string): boolean {
    return this.authenticated() && permittedDestination(url, this.profile());
  }

  destination(candidate: string | null): string {
    return candidate && this.canVisit(candidate)
      ? candidate
      : this.reader()
        ? '/dashboard'
        : '/sucursales';
  }

  invalidateIfCurrent(generation: number): void {
    if (this.generation === generation && this.user()) this.logout('expired');
  }

  logout(reason?: 'expired'): void {
    this.clear();
    this.initialized = true;
    this.channel?.postMessage(reason ? 'expired' : 'logout');
    void this.router.navigate(['/login'], {
      replaceUrl: true,
      queryParams: reason ? { reason } : undefined,
    });
    if (reason) return; // El backend ya rechaza sesiones vencidas; no enviar logout tardio contra un login nuevo.
    this.pending(true);
    this.retryLogout();
  }

  retryLogout(): void {
    if (!this.logoutPending() || this.logoutRunning) return;
    this.logoutRunning = true;
    this.api
      .logout()
      .pipe(finalize(() => (this.logoutRunning = false)))
      .subscribe({
        next: () => {
          this.pending(false);
          this.connectionError.set('');
          this.channel?.postMessage('logout-complete');
        },
        error: () =>
          this.connectionError.set(
            'No se confirm? el cierre de sesi?n en el servidor. Reintente el cierre.',
          ),
      });
  }

  retryRecovery(destination: string | null = null): void {
    if (this.recovering()) return;
    this.initialized = false;
    this.restore().subscribe((valid) => {
      if (valid)
        void this.router.navigateByUrl(this.destination(destination), { replaceUrl: true });
    });
  }

  private pending(value: boolean): void {
    this.logoutPending.set(value);
    try {
      if (value) sessionStorage.setItem('ffdl-logout-pending', '1');
      else sessionStorage.removeItem('ffdl-logout-pending');
    } catch {
      /* Solo marcador no sensible; la seguridad sigue en el servidor. */
    }
  }

  private clear(notify = true): void {
    this.generation++;
    if (notify) this.cancel.next();
    clearTimeout(this.timer);
    this.timer = undefined;
    this.identity.set(null);
    this.branchName.set(null);
    this.deadline.set(0);
    this.recovering.set(false);
    this.restoration = undefined;
  }
}
