import { Component, input, model } from '@angular/core';
import { Field } from '../../core/models/prototype';
@Component({
  selector: 'app-column-selector',
  template: `<details>
    <summary>Seleccionar columnas</summary>
    <fieldset>
      <legend>Columnas visibles</legend>
      @for (f of fields(); track f.key) {
        <label
          ><input type="checkbox" [checked]="selected().includes(f.key)" (change)="toggle(f.key)" />
          {{ f.label }}</label
        >
      }
    </fieldset>
  </details>`,
})
export class ColumnSelector {
  readonly fields = input.required<Field[]>();
  readonly selected = model.required<string[]>();
  toggle(key: string) {
    this.selected.update((keys) =>
      keys.includes(key) ? keys.filter((k) => k !== key) : [...keys, key],
    );
  }
}
