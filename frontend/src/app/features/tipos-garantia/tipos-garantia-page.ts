import { Component, inject } from '@angular/core';
import { CatalogoAcciones } from '../catalogos/catalogo-acciones';
import { CatalogoListadoEstado } from '../catalogos/catalogo-listado-estado';
import { Session } from '../../core/services/session';
import { Loading } from '../../components/loading/loading';
import { Message } from '../../components/message/message';
import { Pagination } from '../../components/pagination/pagination';

@Component({
  imports: [CatalogoAcciones, Loading, Message, Pagination],
  templateUrl: './tipos-garantia-page.html',
  styleUrl: './tipos-garantia-page.scss',
})
export class TiposGarantiaPage {
  readonly session = inject(Session);
  private readonly listado = inject(CatalogoListadoEstado).listado('tipos-garantia', 'tiposGarantia', {
    denegado: 'No tiene permiso para consultar tipos de garantía.',
    error: 'No se pudieron consultar los tipos de garantía.',
  });
  readonly notice = this.listado.notice;
  readonly retry = this.listado.retry;
  readonly query = this.listado.query;
  readonly page = this.listado.page;
  readonly size = this.listado.size;
  readonly state = this.listado.state;
  readonly filtered = this.listado.filtered;
  readonly rows = this.listado.rows;
  readonly deleted = this.listado.deleted;
  readonly search = this.listado.search;
}
