import { Component, computed, inject, signal } from '@angular/core';
import { DataTable } from '../../components/data-table/data-table';
import { Field, Row } from '../../core/models/prototype';
import { MockStore } from '../../core/services/mock-store';
import { PageHeader } from '../../components/page-header/page-header';
import { SearchBar } from '../../components/search-bar/search-bar';
import { Message } from '../../components/message/message';
@Component({
  imports: [DataTable, PageHeader, SearchBar, Message],
  template: `
    <app-page-header
      title="Historial de modificaciones"
      description="Historial ficticio y operaciones de esta sesión. Solo consulta."
    />
    @if (store.session.admin()) {
      <div class="filters">
        <app-search-bar [(query)]="query" /><label
          >Tabla<input [value]="table()" (input)="table.set(value($event))" /></label
        ><label
          >Registro ID<input type="number" min="1" (input)="record.set(value($event))" /></label
        ><label>Desde<input type="date" (input)="from.set(value($event))" /></label
        ><label>Hasta<input type="date" (input)="to.set(value($event))" /></label>
      </div>
      <app-data-table
        caption="Modificaciones simuladas"
        entity="auditoria"
        [fields]="fields"
        [rows]="tableRows()"
      />
    } @else {
      <app-message text="Acceso denegado para el perfil seleccionado." [error]="true" />
    }
  `,
})
export class AuditList {
  readonly fields: Field[] = [
    { key: 'fecha', label: 'Fecha' },
    { key: 'usuarioId', label: 'Usuario ID' },
    { key: 'accion', label: 'Acción' },
    { key: 'tabla', label: 'Tabla' },
    { key: 'registroId', label: 'Registro' },
  ];
  readonly tableRows = computed<Row[]>(() =>
    this.rows().map((a) => ({
      id: a.id,
      fecha: a.fecha,
      usuarioId: a.usuarioId,
      accion: a.accion,
      tabla: a.tabla,
      registroId: a.registroId,
    })),
  );
  readonly store = inject(MockStore);
  readonly query = signal('');
  readonly table = signal('');
  readonly record = signal('');
  readonly from = signal('');
  readonly to = signal('');
  readonly rows = computed(() =>
    this.store
      .audit()
      .filter(
        (a) =>
          (!this.table() || a.tabla.includes(this.table())) &&
          (!this.record() || String(a.registroId) === this.record()) &&
          (!this.from() || a.fecha.slice(0, 10) >= this.from()) &&
          (!this.to() || a.fecha.slice(0, 10) <= this.to()) &&
          `${a.accion} ${a.tabla} ${a.usuarioId} ${a.registroId}`
            .toLowerCase()
            .includes(this.query().toLowerCase()),
      ),
  );
  value(event: Event) {
    return (event.target as HTMLInputElement).value;
  }
}
