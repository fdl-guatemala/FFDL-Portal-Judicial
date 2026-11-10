import { Router } from '@angular/router';
import { Component, DestroyRef, computed, inject, signal } from '@angular/core';
import { toObservable, toSignal } from '@angular/core/rxjs-interop';
import { HttpClient } from '@angular/common/http';
import { combineLatest, Subject, catchError, map, of, startWith, switchMap } from 'rxjs';
import { API_BASE_URL, apiUrl } from '../../core/http/api-config';
import { ApiError } from '../../core/http/api-error';
import { Session } from '../../core/services/session';
import { Loading } from '../../components/loading/loading';
import { Message } from '../../components/message/message';
import { Pagination } from '../../components/pagination/pagination';
import { CatalogosHeader } from '../catalogos/catalogos-header';
import { CatalogoAcciones } from '../catalogos/catalogo-acciones';
import { CatalogoListadoEstado } from '../catalogos/catalogo-listado-estado';

interface CategoriaDocumentoDto { id: number; nombre: string; }
interface ReadState { loading: boolean; data: CategoriaDocumentoDto[] | null; error: string; }

@Component({
  imports: [CatalogoAcciones, Loading, Message, Pagination, CatalogosHeader],
  styleUrl: './categorias-documentos-page.scss',
  template: `
    <app-catalogos-header active="/categorias-documentos"
      [canCreate]="session.canWrite('categorias-documentos', true)"
      createPath="/categorias-documentos/nuevo" />
    @if (notice()) { <p role="status">{{ notice() }}</p> }
    <section class="filter-card" aria-labelledby="filters-title">
      <h2 id="filters-title">Buscar categorías de documento</h2>
      <label class="search-control"><span class="sr-only">Buscar por nombre</span>
        <input type="search" [value]="query()" (input)="search($event)" placeholder="Nombre de la categoría…" />
      </label>
    </section>
    <div class="results-toolbar"><h2>Categorías registradas</h2>
      <span class="result-count" role="status">{{ state().loading ? 'Cargando…' : filtered().length + ' resultados' }}</span>
    </div>
    @if (state().loading) { <app-loading /> }
    @else if (state().error) { <app-message [text]="state().error" [error]="true" />
      <button class="clear" type="button" (click)="retry.next()">Volver a consultar</button> }
    @else if (!filtered().length) { <p class="empty" role="status">No hay categorías registradas.</p> }
    @else {
      <div class="listing-table"><div class="table-wrap" tabindex="0" role="region" aria-label="Categorías de documento">
        <table><caption>Categorías de documento registradas</caption><thead><tr><th scope="col">Nombre</th>
          @if (session.canWrite('categorias-documentos')) { <th scope="col">Acciones</th> }</tr></thead>
          <tbody>@for (row of rows(); track row.id) { <tr><td>{{ row.nombre }}</td>
            @if (session.canWrite('categorias-documentos')) { <td><app-catalogo-acciones
              catalog="categorias-documentos" endpoint="categorias-documentos" [registro]="row"
              (deleted)="deleted()" /></td> }</tr>}</tbody>
        </table>
      </div><app-pagination [total]="filtered().length" [(size)]="size" [(page)]="page"
        [integrated]="true" [sizes]="[10, 25, 50]" recordLabel="categorías" /></div>
    }
  `,
})
export class CategoriasDocumentosPage {
  readonly session = inject(Session);
  readonly notice = signal(inject(Router).currentNavigation()?.extras.state?.['catalogSuccess'] ?? '');
  readonly retry = new Subject<void>();
  private readonly http = inject(HttpClient);
  private readonly base = inject(API_BASE_URL);
  private readonly estado = inject(CatalogoListadoEstado);
  private readonly clave = 'categorias-documento:' + this.session.profile().id;
  private readonly inicial = this.estado.obtener(this.clave);
  readonly query = signal(this.inicial.query);
  readonly page = signal(this.inicial.page);
  readonly size = signal(this.inicial.size);
  private readonly result = toSignal(combineLatest([
    toObservable(computed(() => ({ allowed: this.session.reader(), revision: this.session.preview()?.revision }))),
    this.retry.pipe(startWith(undefined)),
  ]).pipe(switchMap(([scope]) => !scope.allowed
    ? of<ReadState>({ loading: false, data: null, error: 'No tiene permiso para consultar categorías.' })
    : this.http.get<CategoriaDocumentoDto[]>(apiUrl(this.base, 'categorias-documentos')).pipe(
      map((data) => ({ loading: false, data, error: '' })),
      catchError((error: unknown) => of<ReadState>({ loading: false, data: null,
        error: error instanceof ApiError ? error.message : 'No se pudieron consultar las categorías.' })),
      startWith<ReadState>({ loading: true, data: null, error: '' }),
    ))), { initialValue: { loading: true, data: null, error: '' } as ReadState });
  readonly state = computed(() => this.result());
  readonly filtered = computed(() => {
    const query = this.query().trim().toLocaleLowerCase('es-GT');
    return (this.state().data ?? []).filter((row) => row.nombre.toLocaleLowerCase('es-GT').includes(query));
  });
  readonly rows = computed(() => this.filtered().slice((this.page() - 1) * this.size(), this.page() * this.size()));
  constructor() {
    inject(DestroyRef).onDestroy(() => this.estado.guardar(this.clave,
      { query: this.query(), page: this.page(), size: this.size() }));
  }
  search(event: Event) { this.query.set((event.target as HTMLInputElement).value); this.page.set(1); }
  deleted() { this.notice.set('Registro eliminado correctamente.'); this.retry.next(); }
}
