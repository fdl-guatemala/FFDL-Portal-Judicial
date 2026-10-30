import { Component, computed, inject } from '@angular/core';
import { ActivatedRoute, RouterLink } from '@angular/router';
import { toSignal } from '@angular/core/rxjs-interop';
import { MockStore } from '../../core/services/mock-store';
import { PageHeader } from '../../components/page-header/page-header';
import { RecordDetails } from '../../components/record-details/record-details';
import { DataTable } from '../../components/data-table/data-table';
import { Message } from '../../components/message/message';
import { feature } from './casos.config';
import { feature as demandados } from '../demandados/demandados.config';
import { feature as actuaciones } from '../actuaciones/actuaciones.config';
import { feature as documentos } from '../documentos/documentos.config';
@Component({
  imports: [RouterLink, PageHeader, RecordDetails, DataTable, Message],
  template: `
    <app-page-header title="Detalle de expediente"
      ><a routerLink="/casos">Volver a casos</a>
      @if (row() && store.canWrite('casos')) {
        <a [routerLink]="['/casos', row()!.id, 'editar']">Editar caso</a>
      }
    </app-page-header>
    <app-message [text]="store.notice()" />
    @if (row(); as record) {
      <app-record-details [row]="record" [fields]="feature.fields" />
      @for (section of sections; track section.key) {
        <section [attr.aria-labelledby]="'section-' + section.key">
          <h2 [id]="'section-' + section.key">{{ section.title }}</h2>
          <div class="actions">
            <a [routerLink]="['/', section.key]" [queryParams]="{ casoId: record.id }">Ver todos</a>
            @if (store.canWrite(section.key, true)) {
              <a [routerLink]="['/', section.key, 'nuevo']" [queryParams]="{ casoId: record.id }"
                >Registrar {{ section.singular }}</a
              >
            }
          </div>
          <app-data-table
            [caption]="section.title + ' del expediente'"
            [entity]="section.key"
            [fields]="columns(section)"
            [rows]="related(section.key, record.id)"
          />
        </section>
      }
    } @else {
      <app-message text="Expediente no encontrado o fuera de su sucursal." [error]="true" />
    }
  `,
})
export class CaseDetail {
  readonly store = inject(MockStore);
  private readonly route = inject(ActivatedRoute);
  private readonly params = toSignal(this.route.paramMap, {
    initialValue: this.route.snapshot.paramMap,
  });
  readonly row = computed(() => this.store.find('casos', Number(this.params().get('id'))));
  readonly feature = feature;
  readonly sections = [demandados, actuaciones, documentos];
  columns(config: typeof feature) {
    return config.fields.filter((f) => config.columns.includes(f.key));
  }
  related(key: typeof feature.key, id: number) {
    return this.store
      .list(key)
      .filter((r) => r['casoId'] === id)
      .sort((a, b) =>
        key === 'actuaciones' ? String(b['fecha']).localeCompare(String(a['fecha'])) : a.id - b.id,
      );
  }
}
