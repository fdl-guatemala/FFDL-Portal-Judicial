import { Component, computed, inject, signal } from '@angular/core';
import { ActivatedRoute, Router, RouterLink } from '@angular/router';
import { toSignal } from '@angular/core/rxjs-interop';
import { Feature } from '../../core/models/prototype';
import { MockStore } from '../../core/services/mock-store';
import { PageHeader } from '../page-header/page-header';
import { DataTable } from '../data-table/data-table';
import { SearchBar } from '../search-bar/search-bar';
import { Message } from '../message/message';
@Component({
  imports: [RouterLink, PageHeader, DataTable, SearchBar, Message],
  template: ` <app-page-header [title]="feature.title" description="Datos ficticios del prototipo.">
      @if (store.canWrite(feature.key, true)) {
        <a [routerLink]="['/', feature.key, 'nuevo']" [queryParams]="{ casoId: caseId() || null }"
          >Crear {{ feature.singular }}</a
        >
      }
    </app-page-header>
    <app-message [text]="store.notice()" />
    <div class="filters">
      <app-search-bar [(query)]="query" />
      @if (related) {
        <label
          >Expediente<select [value]="caseId()" (change)="setCase($event)">
            <option value="">Todos</option>
            @for (c of store.cases(); track c.id) {
              <option [value]="c.id">{{ store.label('casos', c.id) }}</option>
            }
          </select></label
        >
      }
      @if (feature.key === 'casos') {
        <label
          >Sucursal<select [value]="branch()" (change)="branch.set(value($event))">
            <option value="">Todas las accesibles</option>
            @for (b of store.list('sucursales'); track b.id) {
              @if (store.session.global() || b.id === store.session.profile().sucursalId) {
                <option [value]="b.id">{{ b['nombre'] }}</option>
              }
            }
          </select></label
        ><label
          >Estado<select (change)="state.set(value($event))">
            <option value="">Todos</option>
            @for (s of store.list('estados'); track s.id) {
              <option [value]="s.id">{{ s['nombre'] }}</option>
            }
          </select></label
        >
      }
      @if (feature.key === 'actuaciones' || feature.key === 'documentos') {
        <label
          >Demandado<select [value]="defendant()" (change)="defendant.set(value($event))">
            <option value="">Todos</option>
            <option value="general">Generales (sin demandado)</option>
            @for (d of defendants(); track d.id) {
              <option [value]="d.id">{{ d['nombre'] }}</option>
            }
          </select></label
        >
      }
    </div>
    <p>{{ rows().length }} registros</p>
    <app-data-table
      [caption]="feature.title"
      [rows]="rows()"
      [fields]="columns"
      [entity]="feature.key"
    />`,
})
export class EntityList {
  private readonly route = inject(ActivatedRoute);
  readonly store = inject(MockStore);
  readonly feature = this.route.snapshot.data['feature'] as Feature;
  private readonly params = toSignal(this.route.queryParamMap, {
    initialValue: this.route.snapshot.queryParamMap,
  });
  readonly caseId = computed(() => this.params().get('casoId') ?? '');
  readonly query = signal('');
  readonly branch = signal('');
  readonly state = signal('');
  readonly defendant = signal('');
  readonly related = ['demandados', 'actuaciones', 'documentos'].includes(this.feature.key);
  readonly columns = this.feature.fields.filter((f) => this.feature.columns.includes(f.key));
  readonly defendants = computed(() =>
    this.store
      .list('demandados')
      .filter((d) => !this.caseId() || String(d['casoId']) === this.caseId()),
  );
  readonly rows = computed(() =>
    this.store
      .list(this.feature.key)
      .filter(
        (r) =>
          (!this.related || !this.caseId() || String(r['casoId']) === this.caseId()) &&
          (!this.branch() || String(r['sucursalId']) === this.branch()) &&
          (!this.state() || String(r['estadoId']) === this.state()) &&
          (!this.defendant() ||
            (this.defendant() === 'general'
              ? !r['demandadoId']
              : String(r['demandadoId']) === this.defendant())) &&
          this.feature.fields.some((f) =>
            String(
              f.relation && r[f.key] ? this.store.label(f.relation, r[f.key]) : (r[f.key] ?? ''),
            )
              .toLocaleLowerCase()
              .includes(this.query().trim().toLocaleLowerCase()),
          ),
      )
      .sort((a, b) =>
        this.feature.key === 'actuaciones'
          ? String(b['fecha']).localeCompare(String(a['fecha']))
          : a.id - b.id,
      ),
  );
  value(event: Event) {
    return (event.target as HTMLSelectElement).value;
  }
  private readonly router = inject(Router);
  setCase(event: Event) {
    this.defendant.set('');
    void this.router.navigate([], {
      relativeTo: this.route,
      queryParams: { casoId: this.value(event) || null },
      queryParamsHandling: 'merge',
    });
  }
}
