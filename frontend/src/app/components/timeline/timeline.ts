import { Component, computed, inject, input } from '@angular/core';
import { RouterLink } from '@angular/router';
import { Row } from '../../core/models/prototype';
import { MockStore } from '../../core/services/mock-store';
@Component({
  selector: 'app-timeline',
  imports: [RouterLink],
  template: ` <ol class="timeline" aria-label="Cronología de actuaciones, más recientes primero">
    @for (entry of sorted(); track entry.id) {
      <li [class.individual]="!!entry['demandadoId']">
        <article>
          <header>
            <time [attr.datetime]="entry['fecha']">{{ entry['fecha'] }}</time> ·
            <strong>{{ entry['demandadoId'] ? 'Individual' : 'General del expediente' }}</strong>
          </header>
          @if (entry['demandadoId']) {
            <p>
              Demandado:
              <a [routerLink]="['/demandados', entry['demandadoId']]">{{
                store.label('demandados', entry['demandadoId'])
              }}</a>
            </p>
          }
          <p class="description">{{ entry['descripcion'] }}</p>
          <p>
            Caso:
            <a [routerLink]="['/casos', entry['casoId']]">{{
              store.label('casos', entry['casoId'])
            }}</a>
          </p>
          <p>Usuario que registra: #{{ entry['usuarioId'] }}</p>
          <a [routerLink]="['/actuaciones', entry.id]">Ver actuación #{{ entry.id }}</a>
        </article>
      </li>
    } @empty {
      <li>No hay actuaciones registradas en este expediente.</li>
    }
  </ol>`,
})
export class Timeline {
  readonly entries = input.required<Row[]>();
  readonly store = inject(MockStore);
  readonly sorted = computed(() =>
    [...this.entries()].sort(
      (a, b) => String(b['fecha']).localeCompare(String(a['fecha'])) || b.id - a.id,
    ),
  );
}
