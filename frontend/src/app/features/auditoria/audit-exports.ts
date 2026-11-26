import { DatePipe, DecimalPipe } from '@angular/common';
import { Component, DestroyRef, inject, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { RouterLink } from '@angular/router';
import { finalize, takeUntil } from 'rxjs';
import { PageHeader } from '../../components/page-header/page-header';
import { DesplazamientoTabla } from '../../components/desplazamiento-tabla';
import { Loading } from '../../components/loading/loading';
import { Message } from '../../components/message/message';
import { AuditoriaApi, ExportacionDto } from '../../core/services/auditoria-api';
import { Session } from '../../core/services/session';

@Component({
  imports: [DatePipe, DecimalPipe, DesplazamientoTabla, RouterLink, PageHeader, Loading, Message],
  template: `
    <app-page-header
      breadcrumb="Administración / Auditoría / Exportaciones"
      title="Auditoría de exportaciones"
      description="Registro de generación de reportes por usuario y alcance."
      [figma]="true"
      [actionsAside]="true"
    >
      <a class="action-button" routerLink="/auditoria">Volver a Auditoría</a>
    </app-page-header>
    @if (cargando()) {
      <app-loading />
    }
    @if (error()) {
      <app-message [text]="error()" [error]="true" />
      <button type="button" (click)="cargar()">Volver a consultar</button>
    }
    @if (filas().length) {
      @if (desplazamiento.disponible()) {
        <p class="ayuda-desplazamiento" id="ayuda-exportaciones">
          <span aria-hidden="true">↔</span> Desplace la tabla para ver más columnas.
        </p>
      }
      <div
        class="tabla-exportaciones"
        appDesplazamientoTabla
        #desplazamiento="desplazamientoTabla"
        tabindex="0"
        role="region"
        aria-label="Eventos de exportación"
        [attr.aria-describedby]="desplazamiento.disponible() ? 'ayuda-exportaciones' : null"
      >
        <table aria-label="Registro de exportaciones de Reportes">
          <thead>
            <tr>
              <th scope="col">Fecha</th>
              <th scope="col">Actor</th>
              <th scope="col">Alcance</th>
              <th scope="col">Hojas</th>
              <th scope="col">Filas</th>
              <th scope="col">Tamaño</th>
              <th scope="col">Resultado</th>
            </tr>
          </thead>
          <tbody>
            @for (fila of filas(); track fila.id) {
              <tr>
                <td>
                  <time [attr.datetime]="fila.fecha">{{
                    fila.fecha | date: 'dd/MM/yyyy HH:mm:ss'
                  }}</time>
                </td>
                <td>{{ fila.rol }} · #{{ fila.actorId }}</td>
                <td>{{ fila.sucursalId === null ? 'Global' : 'Sucursal #' + fila.sucursalId }}</td>
                <td>
                  @for (hoja of fila.hojas; track hoja.entidad; let ultima = $last) {
                    <span
                      >{{ entidades[hoja.entidad] ?? hoja.entidad
                      }}{{ hoja.filas === null ? '' : ' (' + (hoja.filas | number) + ')'
                      }}{{ ultima ? '' : ', ' }}</span
                    >
                  }
                </td>
                <td>{{ (fila.filas | number) ?? '—' }}</td>
                <td>{{ fila.bytes === null ? '—' : (fila.bytes | number) + ' bytes' }}</td>
                <td>{{ resultados[fila.resultado] }}</td>
              </tr>
            }
          </tbody>
        </table>
      </div>
    } @else if (!cargando() && !error()) {
      <p role="status">No hay eventos de exportación registrados.</p>
    }
    @if (hayMas()) {
      <button class="action-button" type="button" [disabled]="cargando()" (click)="cargar()">
        Cargar eventos anteriores
      </button>
    }
    <p class="nota-exportaciones">
      «Generado» registra la creación del archivo en el servidor. El registro no confirma que se
      guardó en el dispositivo.
    </p>
  `,
  styleUrl: './audit-exports.scss',
})
export class AuditExports {
  private readonly api = inject(AuditoriaApi);
  private readonly session = inject(Session);
  private readonly destroy = inject(DestroyRef);
  readonly filas = signal<ExportacionDto[]>([]);
  readonly cargando = signal(false);
  readonly error = signal('');
  readonly hayMas = signal(false);
  readonly resultados = { GENERADO: 'Generado', RECHAZADO: 'Rechazado', ERROR: 'Error' };
  readonly entidades: Record<string, string> = {
    expedientes: 'Expedientes',
    demandados: 'Demandados',
    grupos: 'Grupos',
    actuaciones: 'Actuaciones',
    documentos: 'Documentos',
  };
  private readonly limite = 25;

  constructor() {
    this.session.contextChanges.pipe(takeUntilDestroyed(this.destroy)).subscribe(() => {
      this.filas.set([]);
      this.error.set('');
      this.hayMas.set(false);
    });
    this.cargar();
  }

  cargar() {
    if (this.cargando() || !this.session.canVisit('/auditoria/exportaciones')) return;
    const revision = this.session.revision();
    this.cargando.set(true);
    this.error.set('');
    this.api
      .exportaciones(this.limite, this.filas().at(-1)?.id)
      .pipe(
        takeUntil(this.session.contextChanges),
        takeUntilDestroyed(this.destroy),
        finalize(() => this.cargando.set(false)),
      )
      .subscribe({
        next: (filas) => {
          if (revision !== this.session.revision()) return;
          this.filas.update((previas) => [...previas, ...filas]);
          this.hayMas.set(filas.length === this.limite);
        },
        error: () => {
          if (revision === this.session.revision())
            this.error.set('No se pudo consultar la auditoría de exportaciones.');
        },
      });
  }
}
