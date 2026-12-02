import { DestroyRef, Service, computed, inject, signal } from '@angular/core';
import { Router } from '@angular/router';
import {
  Observable,
  Subject,
  catchError,
  defaultIfEmpty,
  defer,
  finalize,
  from,
  of,
  shareReplay,
  switchMap,
  takeUntil,
  tap,
  throwError,
} from 'rxjs';
import {
  LoginRequest,
  LoginResponse,
  UsuarioAutenticadoDto,
  VistaPrevia,
} from '../models/auth-api';
import { Entity, Profile } from '../models/prototype';
import { AuthApi } from './auth-api';
import { ApiError } from '../http/api-error';
import { globalScope, permittedDestination, readRecords, writeEntity } from './permissions';
import { SucursalApi } from './sucursal-api';
import { LEGACY_PREPARATION_ENABLED, LEGACY_PREVIEW_ENABLED } from './legacy-preview-pilot';

const anonymous: Profile = { id: 0, nombre: '', rol: '', sucursalId: null };

@Service()
export class Session {
  private readonly api = inject(AuthApi);
  private readonly legacyPreviewEnabled = inject(LEGACY_PREVIEW_ENABLED);
  private readonly legacyPreparationEnabled = inject(LEGACY_PREPARATION_ENABLED);
  private readonly branches = inject(SucursalApi);
  private readonly router = inject(Router);
  private readonly identity = signal<UsuarioAutenticadoDto | null>(null);
  private readonly historicalExcel = signal<boolean | undefined>(undefined);
  private readonly branchName = signal<string | null>(null);
  private readonly deadline = signal(0);
  private readonly cancel = new Subject<void>();
  private timer?: ReturnType<typeof setTimeout>;
  private generation = 0;
  private initialized = false;
  private readonly logoutRunning = signal(false);
  private restoration?: Observable<boolean>;
  private readonly channel =
    typeof BroadcastChannel === 'undefined' ? undefined : new BroadcastChannel('ffdl-auth');
  readonly connectionError = signal('');
  readonly logoutPending = signal(false);
  readonly logoutInProgress = this.logoutRunning.asReadonly();
  readonly recovering = signal(false);
  readonly user = this.identity.asReadonly();
  readonly preview = signal<VistaPrevia | null>(null);
  readonly contextChanging = signal(false);
  readonly contextChanges = this.cancel.asObservable();
  readonly readOnly = computed(() => this.preview()?.activa === true);
  // Compatibility view for mock modules; anonymous has no privileges.
  readonly profile = computed<Profile>(() => {
    const user = this.user() ?? anonymous,
      preview = this.preview();
    return preview?.activa
      ? { ...user, rol: preview.rol ?? '', sucursalId: preview.sucursalId }
      : user;
  });
  readonly authenticated = computed(() => !!this.user() && Date.now() < this.deadline());
  readonly admin = computed(() => this.authenticated() && this.profile().rol === 'Admin');
  readonly global = computed(() => this.authenticated() && globalScope(this.profile()));
  readonly reader = computed(() => this.authenticated() && readRecords(this.profile()));
  readonly editor = computed(
    () => !this.readOnly() && this.authenticated() && writeEntity(this.profile(), 'casos'),
  );
  readonly branchLabel = computed(() => {
    const id = this.profile().sucursalId;
    if (this.global()) return 'Alcance global';
    return id != null ? (this.branchName() ?? `Sucursal ${id}`) : 'Sin sucursal asignada';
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
        if (event.data === 'preview-changed') this.refreshContext();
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
    this.preview.set(response.vistaPrevia ?? null);
    this.historicalExcel.set(response.historicalExcel);
    this.branchName.set(null);
    this.identity.set(response.usuario);
    clearTimeout(this.timer);
    this.timer = setTimeout(() => this.logout('expired'), Math.min(until - Date.now(), 2147483647));
    const id = this.profile().sucursalId;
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
    return (
      !this.readOnly() && this.authenticated() && writeEntity(this.profile(), entity, creating)
    );
  }

  canVisit(url: string): boolean {
    const path = url.split(/[?#]/, 1)[0];
    if (path === '/reportes')
      return this.reader() && !this.readOnly() && !this.contextChanging() &&
        !this.logoutInProgress() && !this.logoutPending();
    if (/^\/importaciones(?:\/(?:excel-abogado|revision))?$/.test(path)) {
      const admin = this.user()?.rol === 'Admin';
      const allowed = path === '/importaciones/revision' ? admin : (this.historicalExcel() ?? admin);
      return allowed && this.authenticated() && !this.tokenExpired() && !this.readOnly() &&
        !this.contextChanging() && !this.logoutInProgress() && !this.logoutPending();
    }
    if (/^\/legacy-financiero\/lotes(?:\/[^/]+)?$/.test(path)) {
      return (
        this.legacyPreparationEnabled &&
        this.user()?.rol === 'Admin' &&
        this.canVisit('/legacy-financiero') &&
        !this.contextChanging() &&
        !this.logoutInProgress() &&
        !this.logoutPending()
      );
    }
    if (path === '/legacy-financiero')
      return (
        this.legacyPreviewEnabled &&
        this.authenticated() &&
        !this.tokenExpired() &&
        !this.readOnly() &&
        !this.contextChanging() &&
        !this.logoutInProgress() &&
        !this.logoutPending() &&
        (this.user()?.rol === 'Admin' ||
          (['Asistente', 'Asesor legal'].includes(this.user()?.rol ?? '') &&
            !!this.user()?.sucursalId))
      );
    if (this.readOnly()) {
      // Solo pantallas conectadas a la API. No presentar mocks como evidencia de permisos.
      if (
        !/^\/(dashboard|acceso-denegado|estados|oficiales|tipos-juicio|tipos-garantia|juzgados|casos(?:\/(?:registrados\/)?[1-9]\d*)?|demandados\/[1-9]\d*|actuaciones(?:\/[1-9]\d*)?)$/.test(
          path,
        )
      )
        return false;
    }
    return this.authenticated() && permittedDestination(url, this.profile());
  }

  changePreview(cambio: { rolId: number; sucursalId: number | null } | null): Observable<void> {
    return defer(() => {
      if (this.contextChanging()) return throwError(() => new Error('Cambio de vista en curso.'));
      // La navegacion ejecuta canDeactivate antes de cambiar permisos o descartar un formulario.
      const navigation =
        this.router.url === '/dashboard' ? of(true) : from(this.router.navigateByUrl('/dashboard'));
      return navigation.pipe(
        switchMap((allowed) => {
          if (this.contextChanging())
            return throwError(() => new Error('Cambio de vista en curso.'));
          if (!allowed)
            return throwError(() => new Error('Cambio cancelado; conserve sus cambios.'));
          this.contextChanging.set(true);
          this.clear();
          this.initialized = false;
          return this.api.preview(cambio).pipe(
            switchMap(() => this.api.me()),
            tap((response) => this.accept(response)),
            switchMap(() => of(undefined)),
            catchError((error: unknown) => {
              // Un error de red no demuestra que el servidor no haya cambiado el contexto.
              this.initialized = false;
              return this.restore().pipe(switchMap(() => throwError(() => error)));
            }),
            finalize(() => {
              this.contextChanging.set(false);
              this.channel?.postMessage('preview-changed');
            }),
          );
        }),
      );
    });
  }

  refreshContext(): void {
    if (this.contextChanging() || this.logoutPending()) return;
    this.contextChanging.set(true);
    this.clear();
    this.initialized = false;
    this.restore()
      .pipe(finalize(() => this.contextChanging.set(false)))
      .subscribe((valid) => {
        void this.router.navigateByUrl(valid ? this.destination('/dashboard') : '/login', {
          replaceUrl: true,
        });
      });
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

  denyHistoricalExcel(): void {
    this.historicalExcel.set(false);
  }

  logout(reason?: 'expired'): void {
    if (!reason && this.logoutPending()) return;
    this.clear();
    this.initialized = true;
    if (!reason) this.pending(true);
    this.channel?.postMessage(reason ? 'expired' : 'logout');
    void this.router.navigate(['/login'], {
      replaceUrl: true,
      queryParams: reason ? { reason } : undefined,
    });
    if (reason) return; // El backend ya rechaza sesiones vencidas; no enviar logout tardio contra un login nuevo.
    this.retryLogout();
  }

  retryLogout(): void {
    if (!this.logoutPending() || this.logoutRunning()) return;
    this.logoutRunning.set(true);
    this.connectionError.set('');
    this.api
      .logout()
      .pipe(finalize(() => this.logoutRunning.set(false)))
      .subscribe({
        next: () => {
          this.pending(false);
          this.connectionError.set('');
          this.channel?.postMessage('logout-complete');
        },
        error: () =>
          this.connectionError.set(
            'No se pudo confirmar el cierre de sesión en el servidor. Reintente el cierre.',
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
    this.historicalExcel.set(undefined);
    // Mantener la revision durante la peticion de transicion; /me la reemplaza.
    this.branchName.set(null);
    this.deadline.set(0);
    this.recovering.set(false);
    this.restoration = undefined;
  }
}
