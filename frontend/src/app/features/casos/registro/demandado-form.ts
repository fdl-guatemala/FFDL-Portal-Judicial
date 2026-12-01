import { Component, effect, input, signal } from '@angular/core';
import { FormControl } from '@angular/forms';
import { FormField } from '../../../components/form-field/form-field';
import {
  costasProcesalesCalculadas,
  gastosCobranzaAltaManual,
  montoCalculado,
} from './importe-calculado';
import { DefendantForm, defendantFields, moneyKeys } from './registro-form';

@Component({
  selector: 'app-demandado-registro',
  imports: [FormField],
  styles: `
    .field input.calculated-amount {
      background: #fff5d7;
      color: #00234b;
      font-weight: 600;
    }
    .calculated-help {
      color: #526581;
      font-size: 12px;
      margin: 6px 0 0;
    }
    .form-grid {
      grid-template-columns: repeat(2, minmax(0, 1fr));
      gap: 12px 32px;
    }
    @media (max-width: 700px) {
      .form-grid {
        grid-template-columns: 1fr;
      }
    }
  `,
  template: `<div class="form-grid">
    @for (field of fields; track field.key) {
      @if (field.key === 'montoDemanda') {
        <div class="field">
          <label [for]="prefix() + 'monto-calculado'">Monto de demanda (automático)</label>
          <input
            [id]="prefix() + 'monto-calculado'"
            type="text"
            class="calculated-amount"
            readonly
            [value]="preview()"
            placeholder="Complete los seis conceptos"
          />
          <p class="calculated-help">El servidor confirma el importe al guardar.</p>
        </div>
      } @else {
        <app-form-field
          [field]="field"
          [control]="control(field.key)"
          [idPrefix]="prefix()"
          [inputMode]="moneyKeys.includes(field.key) ? 'decimal' : null"
        />
      }
    }
    <div class="field">
      <label [for]="prefix() + 'gastos-cobranza'">Gastos de cobranza</label>
      <input
        [id]="prefix() + 'gastos-cobranza'"
        type="text"
        readonly
        [value]="'Q' + gastosCobranza"
      />
    </div>
  </div>`,
})
export class DemandadoForm {
  readonly form = input.required<DefendantForm>();
  readonly prefix = input.required<string>();
  readonly fields = defendantFields;
  readonly moneyKeys = moneyKeys;
  readonly preview = signal('');
  readonly gastosCobranza = gastosCobranzaAltaManual;
  constructor() {
    effect((onCleanup) => {
      const form = this.form();
      const refresh = () => {
        const costs = form.controls.costasProcesales;
        if (!costs.dirty) {
          const calculated = costasProcesalesCalculadas(form.getRawValue());
          if (costs.value !== calculated) costs.setValue(calculated, { emitEvent: false });
        }
        this.preview.set(montoCalculado({ ...form.getRawValue(), gastosCobranza: this.gastosCobranza }));
      };
      refresh();
      const subscription = form.valueChanges.subscribe(refresh);
      onCleanup(() => subscription.unsubscribe());
    });
  }
  control(key: string): FormControl {
    return this.form().controls[key as keyof DefendantForm['controls']];
  }
}
