import { Component, computed, input, signal } from '@angular/core';
import { Row } from '../../core/models/prototype';
import { Timeline } from '../timeline/timeline';
import { DataTable } from '../data-table/data-table';
import { feature } from '../../features/actuaciones/actuaciones.config';
@Component({
  selector: 'app-actuation-history',
  imports: [Timeline, DataTable],
  template: `<div class="actions" role="group" aria-label="Presentación del historial">
      <button type="button" [attr.aria-pressed]="!table()" (click)="table.set(false)">
        Cronología</button
      ><button type="button" [attr.aria-pressed]="table()" (click)="table.set(true)">Tabla</button>
    </div>
    @if (table()) {
      <app-data-table
        caption="Historial de actuaciones"
        entity="actuaciones"
        [fields]="fields"
        [rows]="sorted()"
      />
    } @else {
      <app-timeline [entries]="entries()" />
    }`,
})
export class ActuationHistory {
  readonly entries = input.required<Row[]>();
  readonly sorted = computed(() =>
    [...this.entries()].sort(
      (a, b) => String(b['fecha']).localeCompare(String(a['fecha'])) || b.id - a.id,
    ),
  );
  readonly table = signal(false);
  readonly fields = feature.fields;
}
