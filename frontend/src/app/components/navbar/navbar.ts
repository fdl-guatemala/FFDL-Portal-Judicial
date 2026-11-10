import { NgOptimizedImage } from '@angular/common';
import { Component, ElementRef, computed, inject, signal, viewChild } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { forkJoin } from 'rxjs';
import { RouterLink } from '@angular/router';
import { Session } from '../../core/services/session';
import { AuthApi } from '../../core/services/auth-api';
import { SucursalApi, SucursalDto } from '../../core/services/sucursal-api';
import { RolVistaPrevia } from '../../core/models/auth-api';

@Component({
  selector: 'app-navbar',
  imports: [RouterLink, NgOptimizedImage],
  styleUrl: './navbar.scss',
  template: `<header class="navbar">
    <a routerLink="/dashboard" class="brand" aria-label="FFDL de Guatemala · Portal Judicial">
      <span class="brand-logo">
        <img
          ngSrc="/brand/ffdl-logo-header.png"
          fill
          disableOptimizedSrcset
          priority
          alt="FFDL de Guatemala"
        />
      </span>
      <span>PORTAL JUDICIAL</span>
    </a>
    <span class="branch">{{ session.branchLabel() }}</span>
    <span class="identity">{{ session.user()?.nombre }} · {{ session.profile().rol }}</span>
    @if (session.preview()?.disponible) {
      <button type="button" class="change-role" (click)="open()" aria-haspopup="dialog">
        Cambiar rol — Vista previa
      </button>
      @if (session.readOnly()) {
        <span class="preview-badge" role="status"
          >Vista previa · {{ session.profile().rol }} · Solo lectura</span
        >
        <button type="button" (click)="apply(null)" [disabled]="session.contextChanging()">
          Volver a Admin
        </button>
      }
    }
    <button type="button" (click)="session.logout()">Cerrar sesión</button>
    @if (session.connectionError()) {
      <p role="alert" class="context-error">{{ session.connectionError() }}</p>
    }
    <dialog #selector aria-labelledby="preview-title" (close)="error.set('')">
      <div class="dialog-heading">
        <h2 id="preview-title">Vista previa de permisos</h2>
        <button type="button" (click)="close()" aria-label="Cerrar selector">×</button>
      </div>
      <p>Consulte datos reales como otro rol, sin modificar registros.</p>
      @if (loading()) {
        <p role="status">Cargando roles y sucursales…</p>
      }
      @if (error()) {
        <p role="alert" class="preview-error">{{ error() }}</p>
      }
      @if (!loading() && roles().length) {
        <form (submit)="$event.preventDefault(); submit()">
          <label for="preview-role">Rol</label>
          <select id="preview-role" size="7" [value]="roleId()" (change)="selectRole($event)">
            @for (role of roles(); track role.id) {
              <option [value]="role.id">{{ role.nombre }}</option>
            }
          </select>
          @if (!globalRole()) {
            <label for="preview-branch">Sucursal</label>
            <select
              id="preview-branch"
              [value]="branchId()"
              (change)="selectBranch($event)"
              required
            >
              <option value="">Seleccione una sucursal</option>
              @for (branch of branches(); track branch.id) {
                <option [value]="branch.id">
                  {{ branch.codigo }} · {{ branch.nombre }} ({{ branch.id }})
                </option>
              }
            </select>
            @if (!branches().length) {
              <p role="status">No hay sucursales disponibles.</p>
            }
          } @else {
            <p>Alcance global</p>
          }
          <p class="preview-note">
            Administrador autenticado: {{ session.user()?.nombre }}. Todos los roles, incluido
            Admin, serán de solo lectura durante la vista previa.
          </p>
          <div class="dialog-actions">
            <button type="button" (click)="close()">Cancelar</button>
            <button
              type="submit"
              class="apply-preview"
              [disabled]="session.contextChanging() || !roleId() || (!globalRole() && !branchId())"
            >
              Aplicar vista
            </button>
          </div>
        </form>
      }
    </dialog>
  </header>`,
})
export class Navbar {
  readonly session = inject(Session);
  private readonly api = inject(AuthApi);
  private readonly branchApi = inject(SucursalApi);
  private readonly selector = viewChild<ElementRef<HTMLDialogElement>>('selector');
  readonly roles = signal<RolVistaPrevia[]>([]);
  readonly branches = signal<SucursalDto[]>([]);
  readonly loading = signal(false);
  readonly error = signal('');
  readonly roleId = signal<number | ''>('');
  readonly branchId = signal<number | ''>('');
  readonly globalRole = computed(() =>
    ['Admin', 'Gerencia general', 'Auditoria', 'Jefe de operaciones'].includes(
      this.roles().find((role) => role.id === this.roleId())?.nombre ?? '',
    ),
  );
  private readonly options = forkJoin({
    roles: this.api.previewRoles(),
    branches: this.branchApi.list(),
  }).pipe(takeUntilDestroyed());

  open(): void {
    this.selector()?.nativeElement.showModal();
    this.loading.set(true);
    this.error.set('');
    this.options.subscribe({
      next: ({ roles, branches }) => {
        this.roles.set(roles);
        this.branches.set(branches);
        this.roleId.set(this.session.preview()?.rolId ?? roles[0]?.id ?? '');
        this.branchId.set(this.session.preview()?.sucursalId ?? '');
        this.loading.set(false);
      },
      error: () => {
        this.roles.set([]);
        this.loading.set(false);
        this.error.set(
          'No se pudieron consultar los roles y sucursales. Cierre y vuelva a intentarlo.',
        );
      },
    });
  }
  close(): void {
    this.selector()?.nativeElement.close();
  }
  selectRole(event: Event): void {
    this.roleId.set(Number((event.target as HTMLSelectElement).value));
  }
  selectBranch(event: Event): void {
    const value = (event.target as HTMLSelectElement).value;
    this.branchId.set(value ? Number(value) : '');
  }
  submit(): void {
    const rolId = this.roleId(),
      branchId = this.branchId();
    if (!rolId || (!this.globalRole() && !branchId)) return;
    this.apply({ rolId, sucursalId: this.globalRole() ? null : Number(branchId) });
  }
  apply(cambio: { rolId: number; sucursalId: number | null } | null): void {
    this.close();
    // La operacion pertenece a Session: debe terminar aunque la cabecera se reconstruya.
    this.session.changePreview(cambio).subscribe({
      error: (error: unknown) => {
        this.session.connectionError.set(
          error instanceof Error ? error.message : 'No se pudo cambiar la vista.',
        );
      },
    });
  }
}
