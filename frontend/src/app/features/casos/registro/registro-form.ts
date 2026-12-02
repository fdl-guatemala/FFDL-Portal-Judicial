import { FormControl, FormGroup, ValidatorFn, Validators } from '@angular/forms';
import { costasProcesalesCalculadas } from './importe-calculado';
import { money } from '../../../core/models/importe';
import { Field } from '../../../core/models/prototype';
import { CasoNuevo, DemandadoRegistro } from '../../../core/models/registro-api';

export const nonBlank: ValidatorFn = (control) =>
  typeof control.value === 'string' && !control.value.trim() ? { required: true } : null;
export const positiveInteger: ValidatorFn = (control) =>
  control.value === null ||
  (Number.isInteger(control.value) && control.value > 0 && control.value <= 2147483647)
    ? null
    : { integer: true };
const text = (max: number, required = false) =>
  new FormControl('', {
    nonNullable: true,
    validators: [Validators.maxLength(max), ...(required ? [Validators.required, nonBlank] : [])],
  });
const amount = (required = true) =>
  new FormControl('', {
    nonNullable: true,
    validators: [money(), ...(required ? [Validators.required] : [])],
  });
const reference = (required = false) =>
  new FormControl<number | null>(null, [
    positiveInteger,
    ...(required ? [Validators.required] : []),
  ]);
const date: ValidatorFn = (control) => {
  if (!control.value) return null;
  if (!/^\d{4}-\d{2}-\d{2}$/.test(control.value)) return { date: true };
  const parsed = new Date(control.value + 'T00:00:00Z');
  return Number.isFinite(parsed.getTime()) && parsed.toISOString().slice(0, 10) === control.value
    ? null
    : { date: true };
};

export function caseForm(editing = false) {
  const historicalFlag = () =>
    new FormControl<boolean | null>(false, {
      nonNullable: true,
      validators: [
        (control) =>
          typeof control.value === 'boolean' || (editing && control.value === null)
            ? null
            : { boolean: true },
      ],
    });
  return new FormGroup({
    sucursalId: reference(true),
    correlativo: reference(),
    noAsistenciaFinanciera: text(50),
    tipoGarantiaId: reference(),
    fechaTrasladoJuridico: new FormControl('', {
      nonNullable: true,
      validators: [date],
    }),
    juzgado: text(150),
    juzgadoId: reference(),
    noProceso: text(50),
    transaccion: historicalFlag(),
    noExpediente: text(50),
    oficialId: reference(),
    tipoJuicioId: reference(),
    estadoId: reference(),
    fechaPresentacionDemanda: new FormControl('', { nonNullable: true, validators: [date] }),
    demandaPresentada: new FormControl(true, { nonNullable: true }),
    conLugar: new FormControl(false, { nonNullable: true }),
    oficiosEntregadosJuzgado: new FormControl(false, { nonNullable: true }),
    oficiosBancosPresentados: new FormControl(false, { nonNullable: true }),
    oficioSalarioPresentado: new FormControl(false, { nonNullable: true }),
    cancelado: historicalFlag(),
    desistido: new FormControl(false, { nonNullable: true }),
    archivado: new FormControl(false, { nonNullable: true }),
  });
}
export function defendantForm() {
  return new FormGroup({
    nombre: text(150, true),
    montoDemanda: amount(false),
    costasProcesales: amount(),
    capital: amount(),
    gastosAdministrativos: amount(),
    mora: amount(),
    edictos: amount(),
    origenDatos: text(30),
    referenciaOrigen: text(150),
    cartera: new FormControl<ProcedenciaFormulario | null>(null),
    carteraPendiente: new FormControl(false, {
      nonNullable: true,
      validators: [(c) => (c.value ? { cartera: true } : null)],
    }),
  });
}
export type DefendantForm = ReturnType<typeof defendantForm>;
export interface ProcedenciaFormulario {
  token: string;
  codOpera: string;
  sucursalId: number;
  expiresAt: string;
}
export function invalidarCartera(form: DefendantForm): void {
  if (form.controls.cartera.value) {
    form.controls.cartera.setValue(null);
    form.controls.carteraPendiente.setValue(true);
  }
}
export function validarCartera(form: DefendantForm, sucursalId?: number | null): boolean {
  const source = form.controls.cartera.value;
  if (
    source &&
    (!Number.isFinite(Date.parse(source.expiresAt)) ||
      Date.parse(source.expiresAt) <= Date.now() ||
      (sucursalId !== undefined && source.sucursalId !== sucursalId))
  )
    invalidarCartera(form);
  return !form.controls.carteraPendiente.value;
}
export const defendantFields: Field[] = [
  { key: 'nombre', label: 'Nombre del demandado', required: true, max: 150 },
  { key: 'montoDemanda', label: 'Monto de demanda (automático)', readonly: true },
  ...[
    ['capital', 'Capital'],
    ['gastosAdministrativos', 'Gastos administrativos'],
    ['mora', 'Mora'],
    ['edictos', 'Edictos'],
    ['costasProcesales', 'Costas procesales (automático, editable)'],
  ].map(([key, label]) => ({ key, label, required: true })),
  { key: 'referenciaOrigen', label: 'Referencia de origen', max: 150 },
];
export const moneyKeys = [
  'capital',
  'gastosAdministrativos',
  'mora',
  'edictos',
  'montoDemanda',
  'costasProcesales',
];
export function optionalText(value: string): string | null {
  return value.trim() || null;
}
export function defendantPayload(form: DefendantForm): DemandadoRegistro {
  validarCartera(form);
  if (!form.controls.costasProcesales.dirty) {
    form.controls.costasProcesales.setValue(costasProcesalesCalculadas(form.getRawValue()), {
      emitEvent: false,
    });
  }
  if (form.invalid) throw new Error('Revise los datos del demandado.');
  const value = form.getRawValue();
  // Transport conversion only, after lexical validation. No arithmetic, rounding or derived amounts.
  return {
    nombre: value.nombre.trim(),
    costasProcesales: form.controls.costasProcesales.dirty ? Number(value.costasProcesales) : null,
    capital: Number(value.capital),
    gastosAdministrativos: Number(value.gastosAdministrativos),
    mora: Number(value.mora),
    edictos: Number(value.edictos),
    origenDatos: null,
    referenciaOrigen: optionalText(value.referenciaOrigen),
    ...(value.cartera ? { procedenciaCartera: value.cartera.token } : {}),
  };
}
export function casePayload(form: ReturnType<typeof caseForm>, sucursalId: number): CasoNuevo {
  const value = form.getRawValue();
  return {
    ...value,
    sucursalId,
    correlativo: undefined,
    noAsistenciaFinanciera: optionalText(value.noAsistenciaFinanciera),
    juzgado: optionalText(value.juzgado),
    noExpediente: optionalText(value.noExpediente),
    noProceso: optionalText(value.noProceso),
    fechaTrasladoJuridico: optionalText(value.fechaTrasladoJuridico),
    fechaPresentacionDemanda: optionalText(value.fechaPresentacionDemanda),
  };
}
