import { Component, computed, inject } from '@angular/core';
import { ActivatedRoute, RouterLink } from '@angular/router';
import { toSignal } from '@angular/core/rxjs-interop';
import { Entity, Field, Row } from '../../core/models/prototype';
import { MockStore } from '../../core/services/mock-store';
import { PageHeader } from '../../components/page-header/page-header';
import { RecordDetails } from '../../components/record-details/record-details';
import { DataTable } from '../../components/data-table/data-table';
import { Message } from '../../components/message/message';
import { Tabs, Tab } from '../../components/tabs/tabs';
import { ActuationHistory } from '../../components/actuation-history/actuation-history';
import { feature } from './casos.config';
import { feature as demandados } from '../demandados/demandados.config';
import { feature as documentos } from '../documentos/documentos.config';
@Component({
  imports: [RouterLink, PageHeader, RecordDetails, DataTable, Message, Tabs, ActuationHistory],
  templateUrl: './case-detail.html',
})
export class CaseDetail {
  readonly store = inject(MockStore);
  private readonly route = inject(ActivatedRoute);
  private readonly params = toSignal(this.route.paramMap, {
    initialValue: this.route.snapshot.paramMap,
  });
  private readonly query = toSignal(this.route.queryParamMap, {
    initialValue: this.route.snapshot.queryParamMap,
  });
  readonly row = computed(() => this.store.find('casos', Number(this.params().get('id'))));
  readonly tabs = computed<Tab[]>(() => [
    { key: 'general', label: 'Información general' },
    { key: 'demandados', label: 'Demandados y datos financieros' },
    { key: 'actuaciones', label: 'Actuaciones y seguimiento' },
    { key: 'documentos', label: 'Documentos' },
    ...(this.store.session.admin() ? [{ key: 'auditoria', label: 'Auditoría' }] : []),
  ]);
  readonly active = computed(
    () => this.tabs().find((t) => t.key === this.query().get('tab'))?.key ?? 'general',
  );
  readonly title = computed(() => this.tabs().find((t) => t.key === this.active())!.label);
  readonly summary = feature.fields.filter((f) =>
    [
      'sucursalId',
      'correlativo',
      'noAsistenciaFinanciera',
      'noExpediente',
      'juzgado',
      'oficialId',
      'tipoJuicioId',
      'tipoGarantiaId',
      'estadoId',
      'fechaTrasladoJuridico',
      'fechaPresentacionDemanda',
      'version',
    ].includes(f.key),
  );
  readonly general = feature.fields.filter((f) => !this.summary.includes(f));
  readonly financial = demandados.fields.filter((f) => !['casoId', 'version'].includes(f.key));
  readonly documentFields = documentos.fields.filter((f) =>
    ['nombre', 'casoId', 'demandadoId', 'tipo', 'tamanoBytes', 'subidoEn', 'subidoPor'].includes(
      f.key,
    ),
  );
  readonly auditFields: Field[] = [
    { key: 'fecha', label: 'Fecha' },
    { key: 'usuarioId', label: 'Usuario ID' },
    { key: 'accion', label: 'Acción' },
    { key: 'registroId', label: 'Caso ID' },
  ];
  readonly auditRows = computed<Row[]>(() =>
    !this.store.session.admin() || !this.row()
      ? []
      : this.store
          .audit()
          .filter((a) => a.tabla === 'casos' && a.registroId === this.row()!.id)
          .map((a) => ({
            id: a.id,
            fecha: a.fecha,
            usuarioId: a.usuarioId,
            accion: a.accion,
            registroId: a.registroId,
          })),
  );
  related(key: Entity, id: number) {
    return this.store.list(key).filter((r) => r['casoId'] === id);
  }
}
