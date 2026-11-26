import { Component, computed, input } from '@angular/core';
import { FormControl, ReactiveFormsModule } from '@angular/forms';
import { Field, Option } from '../../core/models/prototype';
@Component({
  selector: 'app-form-field',
  imports: [ReactiveFormsModule],
  styleUrl: './form-field.scss',
  template: ` <div class="field">
    <label [for]="controlId()"
      >{{ field().label }}
      @if (field().required) {
        <span aria-hidden="true">*</span>
      }
    </label>
    @switch (field().type) {
      @case ('number') {
        <input
          type="number"
          [id]="controlId()"
          [formControl]="control()"
          [attr.min]="field().min ?? null"
          [attr.step]="field().step ?? null"
          [attr.aria-required]="field().required || null"
          [attr.aria-invalid]="invalid()"
          [attr.aria-describedby]="invalid() ? controlId() + '-error' : null"
        />
      }
      @case ('select') {
        <select
          [id]="controlId()"
          [formControl]="control()"
          [attr.aria-invalid]="invalid()"
          [attr.aria-describedby]="invalid() ? controlId() + '-error' : null"
          [attr.aria-required]="field().required || null"
        >
          <option [ngValue]="null">{{ nullLabel() }}</option>
          @for (option of options(); track option.value) {
            <option [ngValue]="option.value">{{ option.label }}</option>
          }
        </select>
      }
      @case ('textarea') {
        <textarea
          [id]="controlId()"
          [formControl]="control()"
          [attr.aria-invalid]="invalid()"
          [attr.aria-describedby]="invalid() ? controlId() + '-error' : null"
          rows="3"
          [attr.aria-required]="field().required || null"
        ></textarea>
      }
      @default {
        <input
          [id]="controlId()"
          [type]="field().type || 'text'"
          [formControl]="control()"
          [attr.maxlength]="field().max ?? null"
          [attr.min]="field().min ?? null"
          [attr.step]="field().step ?? null"
          [attr.inputmode]="inputMode()"
          [attr.autocomplete]="
            autocomplete() ?? (field().type === 'password' ? 'new-password' : null)
          "
          [attr.aria-required]="field().required || null"
          [attr.aria-invalid]="invalid()"
          [attr.aria-describedby]="invalid() ? controlId() + '-error' : null"
        />
      }
    }
    @if (invalid()) {
      <small [id]="controlId() + '-error'">{{ errorText() }}</small>
    }
  </div>`,
})
export class FormField {
  readonly nullLabel = input('Sin seleccionar');
  readonly field = input.required<Field>();
  readonly control = input.required<FormControl>();
  readonly options = input<Option[]>([]);
  readonly autocomplete = input<string | null>(null);
  readonly idPrefix = input('');
  readonly inputMode = input<string | null>(null);
  readonly errorMessages = input<Record<string, string>>({});
  readonly controlId = computed(() => 'field-' + this.idPrefix() + this.field().key);
  invalid() {
    return this.control().invalid && this.control().touched;
  }
  errorText() {
    const e = this.control().errors;
    for (const [key, message] of Object.entries(this.errorMessages())) {
      if (e?.[key]) return message;
    }
    if (e?.['required']) return 'Este campo es obligatorio.';
    if (e?.['email']) return 'Ingrese un correo válido.';
    if (e?.['maxlength']) return `Máximo ${this.field().max} caracteres.`;
    if (e?.['min']) return `El mínimo es ${this.field().min}.`;
    if (e?.['money']) return 'Use hasta 10 dígitos enteros y 2 decimales.';
    if (e?.['integer']) return 'Ingrese un número entero.';
    return 'Revise el valor ingresado.';
  }
}
