import { Component, computed, inject, input } from '@angular/core';
import { Router, RouterLink } from '@angular/router';
import { Field, Row } from '../../../core/models/prototype';

const defaultKeys = [
  'correlativo',
  'noAsistenciaFinanciera',
  'demandados',
  'sucursalId',
  'noExpediente',
  'estadoId',
  'ultimaGestion',
];
@Component({
  selector: 'app-expedientes-table',
  imports: [RouterLink],
  template: `<div
    class="table-wrap"
    tabindex="0"
    role="region"
    aria-label="Expedientes registrados; desplazar para ver más columnas"
  >
    <table
      [class.default-columns]="defaultColumns()"
      [style.min-width.px]="defaultColumns() ? 760 : fields().length * 150"
    >
      <caption>
        Expedientes autorizados, una fila por caso. Seleccione una fila o use Enter para abrir el
        expediente.
      </caption>
      <colgroup>
        @for (field of fields(); track field.key) {
          <col [style.width]="defaultColumns() ? width(field.key) : null" />
        }
      </colgroup>
      <thead>
        <tr>
          @for (field of fields(); track field.key) {
            <th scope="col">{{ field.label }}</th>
          }
        </tr>
      </thead>
      <tbody>
        @for (row of rows(); track row.id) {
          <tr
            tabindex="0"
            [attr.aria-label]="rowLabel(row)"
            (click)="open(row, $event)"
            (keydown.enter)="open(row, $event)"
            (keydown.space)="open(row, $event)"
          >
            @for (field of fields(); track field.key; let first = $first) {
              <td
                [class.case-cell]="field.key === 'correlativo'"
                [attr.title]="field.key === 'demandados' ? row['demandados'] : null"
              >
                @if (first) {
                  <a
                    [routerLink]="['/casos/registrados', row.id]"
                    [attr.aria-label]="rowLabel(row)"
                    [class.state-badge]="field.key === 'estadoId'"
                    [class.state-process]="field.key === 'estadoId' && stateTone(row) === 'process'"
                    [class.state-presented]="
                      field.key === 'estadoId' && stateTone(row) === 'presented'
                    "
                    [class.state-cancelled]="
                      field.key === 'estadoId' && stateTone(row) === 'cancelled'
                    "
                    >{{ display(row, field) }}</a
                  >
                } @else if (field.key === 'estadoId') {
                  <span
                    class="state-badge"
                    [class.state-process]="stateTone(row) === 'process'"
                    [class.state-presented]="stateTone(row) === 'presented'"
                    [class.state-cancelled]="stateTone(row) === 'cancelled'"
                    >{{ display(row, field) }}</span
                  >
                } @else {
                  {{ display(row, field) }}
                }
              </td>
            }
          </tr>
        }
      </tbody>
    </table>
  </div>`,
  styles: `
    :host {
      display: block;
      min-width: 0;
    }
    .table-wrap {
      width: 100%;
      max-width: 100%;
      overflow: auto;
      margin: 0;
    }
    table {
      width: 100%;
      table-layout: fixed;
      border-collapse: collapse;
      color: #00234b;
      font-size: 14px;
      line-height: 1.5;
    }
    caption {
      position: absolute;
      width: 1px;
      height: 1px;
      padding: 0;
      overflow: hidden;
      clip-path: inset(50%);
      white-space: nowrap;
    }
    th,
    td {
      border: 0;
      border-bottom: 1px solid #e1e8f1;
      padding: 18px 14px;
      overflow-wrap: anywhere;
      text-align: left;
      vertical-align: middle;
    }
    th {
      background: #eaf0f6;
      font-weight: 600;
      font-size: 12px;
      padding-block: 14px;
    }
    tr:last-child td {
      border-bottom: 0;
    }
    tbody tr:nth-child(even) {
      background: #f8fafd;
    }
    tbody tr:nth-child(odd) {
      background: #fff;
    }
    tbody tr {
      cursor: pointer;
      transition: background-color 0.12s ease;
    }
    tbody tr:hover,
    tbody tr:focus-within {
      background: #edf3fa;
    }
    tbody tr:focus-visible {
      outline: 2px solid #00234b;
      outline-offset: -2px;
    }
    td a {
      color: inherit;
      text-decoration: none;
    }
    td a:hover {
      text-decoration: underline;
    }
    .case-cell {
      font-weight: 700;
    }
    .state-badge {
      display: block;
      width: 100%;
      max-width: 100%;
      padding: 5px 11px;
      border-radius: 999px;
      background: #e9f0fa;
      color: #244d7b;
      font-size: 12px;
      font-weight: 600;
      line-height: 1.4;
    }
    .state-process {
      background: #fff4d2;
      color: #835300;
    }
    .state-presented {
      background: #e5f5ef;
      color: #14634c;
    }
    .state-cancelled {
      background: #edf0f4;
      color: #526581;
    }
    @media (max-width: 1000px) {
      th,
      td {
        padding-inline: 12px;
      }
    }
    @media (prefers-reduced-motion: reduce) {
      tbody tr {
        transition: none;
      }
    }
  `,
})
export class ExpedientesTable {
  private readonly router = inject(Router);
  readonly rows = input.required<Row[]>();
  readonly fields = input.required<Field[]>();
  readonly defaultColumns = computed(
    () =>
      this.fields().length === defaultKeys.length &&
      this.fields().every((field, i) => field.key === defaultKeys[i]),
  );
  width(key: string) {
    return (
      {
        correlativo: '8%',
        noAsistenciaFinanciera: '14%',
        demandados: '24%',
        sucursalId: '14%',
        noExpediente: '14%',
        estadoId: '14%',
        ultimaGestion: '12%',
        totalACobrar: '14%',
      } as Record<string, string>
    )[key];
  }
  rowLabel(row: Row) {
    return `Abrir expediente ID ${row.id}, sucursal ${row['sucursalId']}, correlativo ${row['correlativo']}`;
  }
  stateTone(row: Row): string {
    const state = String(row['estadoId'] ?? '')
      .trim()
      .toLocaleLowerCase('es-GT');
    if (state === 'en proceso') return 'process';
    if (state === 'presentada') return 'presented';
    if (state === 'cancelado') return 'cancelled';
    return 'other';
  }
  open(row: Row, event: Event) {
    if (
      event.defaultPrevented ||
      (event.target instanceof Element && event.target.closest('a,button,input,select,textarea'))
    )
      return;
    if (event instanceof KeyboardEvent) {
      if (event.target !== event.currentTarget) return;
      event.preventDefault();
    } else if (
      !(event instanceof MouseEvent) ||
      event.ctrlKey ||
      event.metaKey ||
      event.shiftKey ||
      event.altKey ||
      globalThis.getSelection()?.isCollapsed === false
    )
      return;
    void this.router.navigate(['/casos/registrados', row.id]);
  }
  display(row: Row, field: Field): string {
    const value =
      field.key === 'demandados' ? (row['demandadosResumen'] ?? row[field.key]) : row[field.key];
    if (value == null && ['cancelado', 'transaccion', 'estadoId'].includes(field.key)) return 'Sin información';
    if (value === null || value === undefined || value === '') return 'Sin dato';
    if (typeof value === 'boolean') return value ? 'Sí' : 'No';
    if (field.key === 'totalACobrar' && typeof value === 'number') {
      return new Intl.NumberFormat('es-GT', {
        style: 'currency',
        currency: 'GTQ',
        minimumFractionDigits: 2,
      }).format(value);
    }
    if (field.type === 'date' && typeof value === 'string') {
      const parts = value.split('-');
      return parts.length === 3 ? parts[2] + '/' + parts[1] + '/' + parts[0] : value;
    }
    if (field.key === 'ultimaGestion' && typeof value === 'string') {
      const parts = value.split('-');
      return parts.length === 3 ? parts[2] + '/' + parts[1] + '/' + parts[0] : value;
    }
    return String(value);
  }
}
