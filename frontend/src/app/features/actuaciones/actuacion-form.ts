import { FormControl, FormGroup, ValidatorFn, Validators } from '@angular/forms';

export const validId = (value: number) =>
  Number.isInteger(value) && value > 0 && value <= 2147483647;
export const validVersion = (value: number) => Number.isSafeInteger(value) && value >= 0;
export function validDate(value: string): boolean {
  if (!/^\d{4}-\d{2}-\d{2}$/.test(value) || value.startsWith('0000')) return false;
  const date = new Date(value + 'T00:00:00Z');
  return Number.isFinite(date.getTime()) && date.toISOString().slice(0, 10) === value;
}
const calendar: ValidatorFn = (c) => (validDate(c.value) ? null : { calendar: true });
const nonBlank: ValidatorFn = (c) =>
  typeof c.value === 'string' && c.value.trim().length ? null : { required: true };
export function actuacionForm() {
  return new FormGroup({
    fecha: new FormControl('', { nonNullable: true, validators: [Validators.required, calendar] }),
    descripcion: new FormControl('', { nonNullable: true, validators: [nonBlank] }),
    demandadoId: new FormControl<number | null>(null),
  });
}
