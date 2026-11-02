import { Component, computed, inject } from '@angular/core';
import { ActivatedRoute, RouterLink } from '@angular/router';
import { toSignal } from '@angular/core/rxjs-interop';
import { JudicialView } from '../../core/services/judicial-view';
import { PageHeader } from '../../components/page-header/page-header';
import { RecordDetails } from '../../components/record-details/record-details';
import { Message } from '../../components/message/message';
import { ActuationHistory } from '../../components/actuation-history/actuation-history';
import { DataTable } from '../../components/data-table/data-table';
import { feature } from './demandados.config';
import { feature as cases } from '../casos/casos.config';
import { feature as documents } from '../documentos/documentos.config';
@Component({
  imports: [RouterLink, PageHeader, RecordDetails, Message, ActuationHistory, DataTable],
  templateUrl: './defendant-detail.html',
})
export class DefendantDetail {
  readonly view = inject(JudicialView);
  readonly store = this.view.store;
  private readonly route = inject(ActivatedRoute);
  private readonly params = toSignal(this.route.paramMap, {
    initialValue: this.route.snapshot.paramMap,
  });
  readonly row = computed(() => this.store.find('demandados', Number(this.params().get('id'))));
  readonly caseRow = computed(() => this.store.find('casos', Number(this.row()?.['casoId'])));
  readonly title = computed(() =>
    String(this.row()?.['nombre'] ?? 'Ficha individual del demandado'),
  );
  readonly caseFields = cases.fields.filter((f) =>
    ['correlativo', 'sucursalId', 'noExpediente', 'juzgado', 'oficialId', 'tipoJuicioId'].includes(
      f.key,
    ),
  );
  readonly info = feature.fields.filter((f) =>
    ['nombre', 'casoId', 'origenDatos', 'referenciaOrigen', 'version'].includes(f.key),
  );
  readonly financial = feature.fields.filter((f) => f.type === 'number');
  readonly documentFields = documents.fields.filter((f) => !['ruta'].includes(f.key));
  readonly history = computed(() =>
    this.row() ? this.view.history(Number(this.row()!['casoId']), this.row()!.id) : [],
  );
  readonly documents = computed(() =>
    this.row() ? this.view.documents(Number(this.row()!['casoId']), this.row()!.id) : [],
  );
}
