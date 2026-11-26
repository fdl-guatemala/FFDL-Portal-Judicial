import { DatePipe, DecimalPipe } from '@angular/common';
import { Component, ElementRef, effect, inject, signal, viewChild } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { PageHeader } from '../../components/page-header/page-header';
import { Message } from '../../components/message/message';
import { Session } from '../../core/services/session';
import { leerCausasHistoricas, leerResumenHistorico, ResumenHistorico } from './resumen-historico';

const RUTA = '/importaciones/revision';

@Component({
  imports: [PageHeader, Message, DatePipe, DecimalPipe],
  styleUrl: './importaciones.scss',
  templateUrl: './revision-migracion.html',
})
export class RevisionMigracion {
  readonly session = inject(Session);
  readonly resumen = signal<ResumenHistorico | null>(null);
  readonly error = signal('');
  readonly leyendo = signal(false);
  private readonly selector = viewChild<ElementRef<HTMLInputElement>>('selector');
  private seleccion = 0;

  constructor() {
    this.session.contextChanges.pipe(takeUntilDestroyed()).subscribe(() => this.limpiar());
    effect(() => {
      if (!this.session.canVisit(RUTA)) this.limpiar();
    });
  }

  async abrir(event: Event) {
    const input = event.target as HTMLInputElement;
    const archivo = input.files?.[0];
    if (!archivo || !this.session.canVisit(RUTA)) return;
    this.limpiar();
    const seleccion = this.seleccion;
    const csv = /\.csv$/i.test(archivo.name);
    if ((!csv && !/\.txt$/i.test(archivo.name)) || !archivo.size || archivo.size > 64 * 1024) {
      this.error.set('Seleccione un resumen .txt o un informe de causas .csv de hasta 64 KiB.');
      return;
    }
    this.leyendo.set(true);
    try {
      const texto = await archivo.text();
      const resumen = csv ? leerCausasHistoricas(texto) : leerResumenHistorico(texto);
      if (seleccion !== this.seleccion || !this.session.canVisit(RUTA)) return;
      if (resumen) this.resumen.set(resumen);
      else this.error.set('El archivo no corresponde a un resumen DRY-RUN compatible o a un informe de causas agrupadas válido.');
    } catch {
      if (seleccion === this.seleccion) this.error.set('No se pudo leer el resumen seleccionado.');
    } finally {
      if (seleccion === this.seleccion) this.leyendo.set(false);
    }
  }

  limpiar() {
    this.seleccion++;
    this.leyendo.set(false);
    this.resumen.set(null);
    this.error.set('');
    const input = this.selector()?.nativeElement;
    if (input) input.value = '';
  }
}
