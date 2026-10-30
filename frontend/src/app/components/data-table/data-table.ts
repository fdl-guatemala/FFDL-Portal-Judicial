import { Component, inject, input } from '@angular/core';
import { RouterLink } from '@angular/router';
import { Entity, Field, Row } from '../../core/models/prototype';
import { MockStore } from '../../core/services/mock-store';
@Component({
  selector: 'app-data-table',
  imports: [RouterLink],
  template: ` <div class="table-wrap" tabindex="0" role="region" [attr.aria-label]="caption()">
    <table>
      <caption>
        {{
          caption()
        }}
      </caption>
      <thead>
        <tr>
          @for (f of fields(); track f.key) {
            <th scope="col">{{ f.label }}</th>
          }
          <th scope="col">Acciones</th>
        </tr>
      </thead>
      <tbody>
        @for (row of rows(); track row.id) {
          <tr>
            @for (f of fields(); track f.key) {
              <td>{{ display(row, f) }}</td>
            }
            <td>
              <a [routerLink]="['/', entity(), row.id]" [attr.aria-label]="'Ver registro ' + row.id"
                >Ver</a
              >
              @if (canEdit()) {
                <a
                  [routerLink]="['/', entity(), row.id, 'editar']"
                  [attr.aria-label]="'Editar registro ' + row.id"
                  >Editar</a
                >
              }
            </td>
          </tr>
        } @empty {
          <tr>
            <td [attr.colspan]="fields().length + 1">
              No hay registros para los filtros seleccionados.
            </td>
          </tr>
        }
      </tbody>
    </table>
  </div>`,
})
export class DataTable {
  readonly store = inject(MockStore);
  readonly rows = input.required<Row[]>();
  readonly fields = input.required<Field[]>();
  readonly entity = input.required<Entity | 'auditoria'>();
  readonly caption = input('Registros');
  canEdit() {
    const entity = this.entity();
    return entity !== 'auditoria' && this.store.canWrite(entity);
  }
  display(row: Row, field: Field): string {
    const value = row[field.key];
    return value === null || value === undefined || value === ''
      ? '—'
      : field.relation
        ? this.store.label(field.relation, value)
        : typeof value === 'boolean'
          ? value
            ? 'Sí'
            : 'No'
          : String(value);
  }
}
