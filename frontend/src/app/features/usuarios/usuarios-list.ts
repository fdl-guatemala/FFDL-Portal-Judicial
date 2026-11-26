import { Component, DestroyRef, ElementRef, computed, inject, signal, viewChild } from '@angular/core';
import { Router, RouterLink } from '@angular/router';
import { toObservable, toSignal } from '@angular/core/rxjs-interop';
import { catchError, combineLatest, map, of, startWith, Subject, switchMap, finalize } from 'rxjs';
import { ApiError } from '../../core/http/api-error';
import { RolDto, UsuarioDto, UsuariosApi } from '../../core/services/usuarios-api';
import { Session } from '../../core/services/session';
import { CatalogoListadoEstado } from '../catalogos/catalogo-listado-estado';
import { Loading } from '../../components/loading/loading';
import { Message } from '../../components/message/message';
import { Pagination } from '../../components/pagination/pagination';
import { ConfirmDialog } from '../../components/confirm-dialog/confirm-dialog';
import { SucursalApi } from '../../core/services/sucursal-api';
import { indicatorScaleFrames, INDICATOR_DURATION, INDICATOR_EASING } from '../../components/tabs/indicator-motion';

interface ReadState {
  loading: boolean;
  data: UsuarioDto[] | null;
  error: string;
}

interface RoleView {
  readonly id: number;
  readonly nombre: string;
  readonly descripcion: string;
  readonly alcance: 'Global' | 'Sucursal';
}

@Component({
  imports: [RouterLink, Loading, Message, Pagination, ConfirmDialog],
  templateUrl: './usuarios-list.html',
  styleUrl: './usuarios-list.scss',
})
export class UsuariosListComponent {
  readonly session = inject(Session);
  readonly canEdit = computed(() => this.session.admin() && !this.session.readOnly());
  private readonly api = inject(UsuariosApi);
  private readonly sucursalesApi = inject(SucursalApi);
  private readonly router = inject(Router);
  private readonly listadoEstado = inject(CatalogoListadoEstado);
  private readonly clave = 'usuarios:' + this.session.profile().id;
  private readonly inicial = this.listadoEstado.obtener(this.clave);
  readonly query = signal(this.inicial.query);
  readonly roleFilter = signal('');
  readonly branchFilter = signal('');
  readonly page = signal(this.inicial.page);
  readonly size = signal(this.inicial.size);
  readonly retry = new Subject<void>();
  readonly busyId = signal<number | null>(null);
  readonly sucursales = signal<import('../../core/services/sucursal-api').SucursalDto[]>([]);
  readonly error = signal('');
  readonly pending = signal<UsuarioDto | null>(null);
  readonly dialog = viewChild.required(ConfirmDialog);
  readonly activeTab = signal<'usuarios' | 'roles'>('usuarios');
  private readonly sectionTabs = viewChild.required<ElementRef<HTMLElement>>('sectionTabs');
  private tabElasticity?: Animation;
  readonly rolesLoading = signal(true);
  readonly rolesError = signal('');
  readonly roles = signal<RolDto[]>([]);
  private readonly branchNames = signal(new Map<number, string>());
  private readonly roleNames = signal(new Map<number, string>());
  readonly roleOptions = computed(() => [...this.roleNames().entries()]);
  readonly roleViews = computed<RoleView[]>(() =>
    this.roles().map((role) => ({
      id: role.id,
      nombre: role.nombre,
      descripcion: this.roleDescription(role.nombre),
      alcance: this.roleScope(role.nombre),
    })),
  );
  private readonly scope = computed(() => ({
    allowed: this.session.admin(),
    revision: this.session.preview()?.revision,
  }));
  private readonly result = toSignal(
    combineLatest([toObservable(this.scope), this.retry.pipe(startWith(undefined))]).pipe(
      switchMap(([scope]) => {
        if (!scope.allowed)
          return of<ReadState>({
            loading: false,
            data: null,
            error: 'No tiene permiso para consultar usuarios.',
          });
        return this.api.listar().pipe(
          map((data) => ({ loading: false, data, error: '' })),
          catchError((error: unknown) =>
            of<ReadState>({
              loading: false,
              data: null,
              error:
                error instanceof ApiError
                  ? error.message
                  : 'No se pudieron consultar los usuarios.',
            }),
          ),
          startWith<ReadState>({ loading: true, data: null, error: '' }),
        );
      }),
    ),
    { initialValue: { loading: true, data: null, error: '' } as ReadState },
  );
  readonly state = computed(() => this.result());
  readonly filtered = computed(() => {
    const query = this.query().trim().toLocaleLowerCase('es-GT');
    return (this.state().data ?? []).filter((user) =>
      (!this.roleFilter() || String(user.rolId) === this.roleFilter()) &&
      (!this.branchFilter() ||
        (this.branchFilter() === 'global'
          ? user.sucursalId === null
          : String(user.sucursalId) === this.branchFilter())) &&
      [user.nombre, user.correo, this.roleName(user.rolId), this.branchName(user.sucursalId)]
        .join(' ')
        .toLocaleLowerCase('es-GT')
        .includes(query),
    );
  });
  readonly rows = computed(() =>
    this.filtered().slice((this.page() - 1) * this.size(), this.page() * this.size()),
  );

  constructor() {
    inject(DestroyRef).onDestroy(() => this.tabElasticity?.cancel());
    this.sucursalesApi.list().subscribe({
      next: (branches) => {
        this.sucursales.set(branches);
        this.branchNames.set(new Map(branches.map((branch) => [branch.id, branch.nombre])));
      },
    });
    this.api.roles().subscribe({
      next: (roles) => {
        this.roles.set(roles);
        this.roleNames.set(new Map(roles.map((role) => [role.id, role.nombre])));
        this.rolesLoading.set(false);
      },
      error: (error: unknown) => {
        this.rolesLoading.set(false);
        this.rolesError.set(
          error instanceof ApiError ? error.message : 'No se pudieron consultar los roles.',
        );
      },
    });
    inject(DestroyRef).onDestroy(() =>
      this.listadoEstado.guardar(this.clave, {
        query: this.query(),
        page: this.page(),
        size: this.size(),
      }),
    );
  }

  selectTab(tab: 'usuarios' | 'roles') {
    this.activeTab.set(tab);
  }

  // Presentation only: translation remains controlled by activeTab and CSS.
  animateTabIndicator(tab: 'usuarios' | 'roles') {
    if (tab === this.activeTab()) return;
    const element = this.sectionTabs().nativeElement;
    if (typeof element.animate !== 'function' || typeof window.matchMedia !== 'function') return;
    const reduced = window.matchMedia('(prefers-reduced-motion: reduce)');
    const current = getComputedStyle(element, '::before').getPropertyValue('scale');
    this.tabElasticity?.cancel();
    if (reduced.matches) return;
    const animation = element.animate(indicatorScaleFrames(current && current !== 'none' ? current : '1 1'),
      { duration: INDICATOR_DURATION, easing: INDICATOR_EASING, pseudoElement: '::before' });
    this.tabElasticity = animation;
    const stopForReducedMotion = () => { if (reduced.matches) animation.cancel(); };
    reduced.addEventListener('change', stopForReducedMotion);
    const cleanup = () => reduced.removeEventListener('change', stopForReducedMotion);
    animation.addEventListener('finish', cleanup, { once: true });
    animation.addEventListener('cancel', cleanup, { once: true });
  }

  roleDescription(name: string) {
    const descriptions: Record<string, string> = {
      Admin: 'Administración global del portal.',
      Asistente: 'Gestión operativa dentro de su sucursal.',
      'Asesor legal': 'Gestión legal dentro de su sucursal.',
      'Gerente de sucursal': 'Consulta de la sucursal asignada.',
      'Gerencia general': 'Consulta global de la operación.',
      Auditoria: 'Consulta global para auditoría.',
      'Jefe de operaciones': 'Consulta global de operaciones.',
    };
    return descriptions[name] ?? 'Rol configurado en el backend.';
  }

  roleScope(name: string): 'Global' | 'Sucursal' {
    return ['Asistente', 'Asesor legal', 'Gerente de sucursal'].includes(name)
      ? 'Sucursal'
      : 'Global';
  }

  branchName(id: number | null) {
    return id === null ? 'Global' : (this.branchNames().get(id) ?? `Sucursal #${id}`);
  }

  roleName(id: number) {
    return this.roleNames().get(id) ?? `Rol #${id}`;
  }

  search(event: Event) {
    this.query.set((event.target as HTMLInputElement).value);
    this.page.set(1);
  }

  value(event: Event) {
    return (event.target as HTMLSelectElement).value;
  }

  edit(user: UsuarioDto) {
    void this.router.navigate(['/usuarios', user.id, 'editar']);
  }

  askDelete(user: UsuarioDto) {
    if (!this.canEdit() || this.busyId() !== null) return;
    this.error.set('');
    this.pending.set(user);
    this.dialog().open();
  }

  remove() {
    const user = this.pending();
    this.pending.set(null);
    if (!user || !this.canEdit() || this.busyId() !== null) return;
    this.busyId.set(user.id);
    this.api
      .eliminar(user.id, user.version)
      .pipe(finalize(() => this.busyId.set(null)))
      .subscribe({
        next: () => {
          if (this.rows().length === 1 && this.page() > 1) this.page.update((value) => value - 1);
          this.retry.next();
        },
        error: (error: unknown) =>
          this.error.set(
            error instanceof ApiError
              ? error.message
              : 'No se pudo eliminar el usuario. Vuelva a consultar antes de reintentar.',
          ),
      });
  }

  cancelDelete() {
    this.pending.set(null);
  }
}
