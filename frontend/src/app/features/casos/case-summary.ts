import { Component, computed, inject, linkedSignal, signal } from '@angular/core';
import { RouterLink } from '@angular/router';
import { Field } from '../../core/models/prototype';
import { JudicialView } from '../../core/services/judicial-view';
import { PageHeader } from '../../components/page-header/page-header';
import { SearchBar } from '../../components/search-bar/search-bar';
import { DataTable } from '../../components/data-table/data-table';
import { ColumnSelector } from '../../components/column-selector/column-selector';
import { Pagination } from '../../components/pagination/pagination';
import { feature } from './casos.config';
@Component({
  selector: 'app-case-summary',
  imports: [RouterLink, PageHeader, SearchBar, DataTable, ColumnSelector, Pagination],
  templateUrl: './case-summary.html',
})
export class CaseSummary {
  readonly view = inject(JudicialView);
  readonly store = this.view.store;
  readonly query = signal('');
  readonly branch = signal('');
  readonly state = signal('');
  readonly trial = signal('');
  readonly from = signal('');
  readonly to = signal('');
  readonly order = signal('correlativo');
  readonly descending = signal(false);
  readonly size = signal(10);
  readonly allFields: Field[] = [
    ...feature.fields,
    { key: 'demandados', label: 'Demandados' },
    { key: 'ultimaGestion', label: 'Última gestión (descripción)' },
    { key: 'totalCobrar', label: 'Total a cobrar (pendiente)' },
  ];
  readonly selected = signal([
    'correlativo',
    'sucursalId',
    'noAsistenciaFinanciera',
    'demandados',
    'fechaTrasladoJuridico',
    'juzgado',
    'noExpediente',
    'oficialId',
    'tipoJuicioId',
    'estadoId',
    'ultimaGestion',
    'totalCobrar',
  ]);
  readonly fields = computed(() =>
    this.selected().map((k) => this.allFields.find((f) => f.key === k)!),
  );
  readonly filtered = computed(() =>
    this.view.summary().filter(
      (r) =>
        (!this.branch() || String(r['sucursalId']) === this.branch()) &&
        (!this.state() || String(r['estadoId']) === this.state()) &&
        (!this.trial() || String(r['tipoJuicioId']) === this.trial()) &&
        (!this.from() || String(r['fechaTrasladoJuridico']) >= this.from()) &&
        (!this.to() || String(r['fechaTrasladoJuridico']) <= this.to()) &&
        ['correlativo', 'noExpediente', 'noAsistenciaFinanciera', 'demandados'].some((k) =>
          String(r[k] ?? '')
            .toLocaleLowerCase()
            .includes(this.query().trim().toLocaleLowerCase()),
        ),
    ),
  );
  readonly sorted = computed(() =>
    [...this.filtered()].sort((a, b) => {
      const key = this.order();
      const f = this.allFields.find((f) => f.key === key);
      const av = f?.relation ? this.store.label(f.relation, a[key]) : a[key];
      const bv = f?.relation ? this.store.label(f.relation, b[key]) : b[key];
      return (
        (String(av ?? '').localeCompare(String(bv ?? ''), 'es', { numeric: true }) || a.id - b.id) *
        (this.descending() ? -1 : 1)
      );
    }),
  );
  readonly page = linkedSignal({
    source: () => ({ rows: this.sorted(), size: this.size() }),
    computation: () => 1,
  });
  readonly rows = computed(() =>
    this.sorted().slice((this.page() - 1) * this.size(), this.page() * this.size()),
  );
  value(e: Event) {
    return (e.target as HTMLInputElement).value;
  }
}
