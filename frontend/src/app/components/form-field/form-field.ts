import { Component, input } from '@angular/core';
import { FormControl, ReactiveFormsModule } from '@angular/forms';
import { Field, Option } from '../../core/models/prototype';
@Component({
  selector: 'app-form-field',
  imports: [ReactiveFormsModule],
  template: ` <div class="field">
    <label [for]="'field-' + field().key"
      >{{ field().label }}
      @if (field().required) {
        <span aria-label="obligatorio">*</span>
      }
    </label>
    @switch (field().type) {
      @case ('select') {
        <select
          [id]="'field-' + field().key"
          [formControl]="control()"
          [attr.aria-invalid]="invalid()"
          [attr.aria-describedby]="invalid() ? 'error-' + field().key : null"
        >
          <option [ngValue]="null">Sin seleccionar</option>
          @for (option of options(); track option.value) {
            <option [ngValue]="option.value">{{ option.label }}</option>
          }
        </select>
      }
      @case ('textarea') {
        <textarea
          [id]="'field-' + field().key"
          [formControl]="control()"
          [attr.aria-invalid]="invalid()"
          [attr.aria-describedby]="invalid() ? 'error-' + field().key : null"
          rows="3"
        ></textarea>
      }
      @default {
        <input
          [id]="'field-' + field().key"
          [type]="field().type || 'text'"
          [formControl]="control()"
          [attr.maxlength]="field().max ?? null"
          [attr.min]="field().min ?? null"
          [attr.step]="field().step ?? null"
          [attr.autocomplete]="field().type === 'password' ? 'new-password' : null"
          [attr.aria-invalid]="invalid()"
          [attr.aria-describedby]="invalid() ? 'error-' + field().key : null"
        />
      }
    }
    @if (invalid()) {
      <small [id]="'error-' + field().key">{{ errorText() }}</small>
    }
  </div>`,
})
export class FormField {
  readonly field = input.required<Field>();
  readonly control = input.required<FormControl>();
  readonly options = input<Option[]>([]);
  invalid() {
    return this.control().invalid && this.control().touched;
  }
  errorText() {
    const e = this.control().errors;
    if (e?.['required']) return 'Este campo es obligatorio.';
    if (e?.['email']) return 'Ingrese un correo válido.';
    if (e?.['maxlength']) return `Máximo ${this.field().max} caracteres.`;
    if (e?.['min']) return `El mínimo es ${this.field().min}.`;
    if (e?.['money']) return 'Use hasta 10 dígitos enteros y 2 decimales.';
    if (e?.['integer']) return 'Ingrese un número entero.';
    return 'Revise el valor ingresado.';
  }
}
