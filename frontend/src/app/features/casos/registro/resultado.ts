import { DecimalPipe } from '@angular/common';
import { Component, input } from '@angular/core';
import { RegistroRespuesta } from '../../../core/models/registro-api';
import { CasoDto } from '../../../core/models/expediente-api';
import { feature } from '../casos.config';

@Component({
  selector: 'app-registro-resultado',
  imports: [DecimalPipe],
  styles: `
    section {
      background: #fff;
      border: 1px solid #dfe6ef;
      border-radius: 11px;
      padding: 20px;
      margin-block: 24px;
    }
    h2,
    h3 {
      color: #00234b;
    }
    dd {
      overflow-wrap: anywhere;
    }
  `,
  template: `<section aria-labelledby="result-case-heading">
      <h2 id="result-case-heading">Expediente {{ data().caso.id }} · Información registrada</h2>
      <dl class="details">
        <div>
          <dt>ID del expediente</dt>
          <dd>{{ data().caso.id }}</dd>
        </div>
        @for (field of fields; track field.key) {
          <div>
            <dt>{{ field.label }}</dt>
            <dd>{{ caseValue(field.key) }}</dd>
          </div>
        }
      </dl>
      @if (data().grupo; as group) {
        <h3>Grupo de crédito</h3>
        <dl class="details">
          <div>
            <dt>Código</dt>
            <dd>{{ group.codigo }}</dd>
          </div>
          <div>
            <dt>Nombre</dt>
            <dd>{{ group.nombre ?? 'Sin información' }}</dd>
          </div>
          <div>
            <dt>ID / versión</dt>
            <dd>{{ group.id }} / {{ group.version }}</dd>
          </div>
        </dl>
      }
    </section>
    <h2>Demandados e importes individuales</h2>
    @for (person of data().demandados; track person.id) {
      <section [attr.aria-labelledby]="'result-person-' + person.id">
        <h3 [id]="'result-person-' + person.id">{{ person.nombre }}</h3>
        <dl class="details">
          <div>
            <dt>ID / versión</dt>
            <dd>{{ person.id }} / {{ person.version }}</dd>
          </div>
          <div>
            <dt>Monto de demanda</dt>
            <dd>
              {{
                person.montoDemanda === null
                  ? 'Desconocido'
                  : (person.montoDemanda | number: '1.2-2')
              }}
            </dd>
          </div>
          <div>
            <dt>Capital</dt>
            <dd>{{ person.capital | number: '1.2-2' }}</dd>
          </div>
          <div>
            <dt>Gastos administrativos</dt>
            <dd>{{ person.gastosAdministrativos | number: '1.2-2' }}</dd>
          </div>
          <div>
            <dt>Mora</dt>
            <dd>{{ person.mora | number: '1.2-2' }}</dd>
          </div>
          <div>
            <dt>Saldo del sistema</dt>
            <dd>
              {{
                person.saldoSistema === null
                  ? 'Desconocido'
                  : (person.saldoSistema | number: '1.2-2')
              }}
            </dd>
          </div>
          <div>
            <dt>Gastos de cobranza</dt>
            <dd>{{ person.gastosCobranza | number: '1.2-2' }}</dd>
          </div>
          <div>
            <dt>Costas procesales</dt>
            <dd>
              {{
                person.costasProcesales === null
                  ? 'Desconocido'
                  : (person.costasProcesales | number: '1.2-2')
              }}
            </dd>
          </div>
          <div>
            <dt>Edictos</dt>
            <dd>{{ person.edictos | number: '1.2-2' }}</dd>
          </div>
          <div>
            <dt>Total a cobrar</dt>
            <dd>
              {{
                person.totalCobrar === null ? 'Desconocido' : (person.totalCobrar | number: '1.2-2')
              }}
            </dd>
          </div>
          <div>
            <dt>Origen de datos</dt>
            <dd>{{ person.origenDatos ?? 'Sin información' }}</dd>
          </div>
          <div>
            <dt>Referencia de origen</dt>
            <dd>{{ person.referenciaOrigen ?? 'Sin información' }}</dd>
          </div>
        </dl>
      </section>
    } @empty {
      <p>No hay demandados disponibles para este expediente.</p>
    }`,
})
export class RegistroResultado {
  readonly data = input.required<RegistroRespuesta>();
  readonly fields = feature.fields;
  caseValue(key: string): string {
    const value = this.data().caso[key as keyof CasoDto];
    return value === null || value === undefined || value === ''
      ? 'Sin información'
      : typeof value === 'boolean'
        ? value
          ? 'Sí'
          : 'No'
        : String(value);
  }
}
