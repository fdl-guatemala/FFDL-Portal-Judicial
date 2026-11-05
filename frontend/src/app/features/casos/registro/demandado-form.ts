import { Component, input } from '@angular/core';
import { FormControl } from '@angular/forms';
import { FormField } from '../../../components/form-field/form-field';
import { DefendantForm, defendantFields, moneyKeys } from './registro-form';

@Component({
  selector: 'app-demandado-registro',
  imports: [FormField],
  styles: `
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
      <app-form-field
        [field]="field"
        [control]="control(field.key)"
        [idPrefix]="prefix()"
        [inputMode]="moneyKeys.includes(field.key) ? 'decimal' : null"
      />
    }
  </div>`,
})
export class DemandadoForm {
  readonly form = input.required<DefendantForm>();
  readonly prefix = input.required<string>();
  readonly fields = defendantFields;
  readonly moneyKeys = moneyKeys;
  control(key: string): FormControl {
    return this.form().controls[key as keyof DefendantForm['controls']];
  }
}
