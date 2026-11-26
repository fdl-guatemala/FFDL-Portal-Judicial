import { CasoDto, DemandadoDto } from '../../../core/models/expediente-api';
import { CasoActualizacion, DemandadoActualizacion } from '../../../core/models/edicion-api';
import { caseForm, casePayload, defendantForm } from '../registro/registro-form';

export const baseKeys = [
  'capital',
  'gastosAdministrativos',
  'mora',
  'gastosCobranza',
  'edictos',
  'costasProcesales',
] as const;
export const moneyPattern = /^\d{1,10}(\.\d{1,2})?$/;
export function compatibleBase(value: unknown): value is number {
  return (
    typeof value === 'number' &&
    Number.isFinite(value) &&
    value >= 0 &&
    moneyPattern.test(String(value))
  );
}
export function compatibleBases(person: DemandadoDto): boolean {
  return baseKeys.every(
    (key) => (key === 'costasProcesales' && person[key] === null) || compatibleBase(person[key]),
  );
}
export function validVersion(value: unknown): value is number {
  return typeof value === 'number' && Number.isSafeInteger(value) && value >= 0;
}
// Preserve existing null/empty/whitespace when a text field was not changed.
function editedText(value: string, original: string | null): string | null {
  return value === (original ?? '') ? original : value.trim() || null;
}
export function fillCase(form: ReturnType<typeof caseForm>, original: CasoDto) {
  form.reset({
    ...original,
    noAsistenciaFinanciera: original.noAsistenciaFinanciera ?? '',
    juzgado: original.juzgado ?? '',
    noExpediente: original.noExpediente ?? '',
    noProceso: original.noProceso ?? '',
    juzgadoId: original.juzgadoId ?? null,
    transaccion: original.transaccion ?? null,
    fechaTrasladoJuridico: original.fechaTrasladoJuridico ?? '',
    fechaPresentacionDemanda: original.fechaPresentacionDemanda ?? '',
  });
  form.controls.sucursalId.disable();
}
export function fillPerson(form: ReturnType<typeof defendantForm>, original: DemandadoDto) {
  form.reset({
    nombre: original.nombre,
    montoDemanda: original.montoDemanda === null ? '' : String(original.montoDemanda),
    capital: String(original.capital ?? ''),
    gastosAdministrativos: String(original.gastosAdministrativos ?? ''),
    mora: String(original.mora ?? ''),
    gastosCobranza: String(original.gastosCobranza ?? ''),
    edictos: String(original.edictos ?? ''),
    costasProcesales: String(original.costasProcesales ?? ''),
    origenDatos: original.origenDatos ?? '',
    referenciaOrigen: original.referenciaOrigen ?? '',
  });
  for (const key of [...baseKeys, 'origenDatos', 'referenciaOrigen'] as const)
    form.controls[key].disable();
}
export function caseUpdate(
  form: ReturnType<typeof caseForm>,
  original: CasoDto,
  grupoId: number | null = original.grupoId,
  grupo: { codigo: string; nombre: string | null } | null = null,
): CasoActualizacion {
  if (form.invalid || !validVersion(original.version))
    throw new Error('Revise los campos del expediente y su versión.');
  const value = form.getRawValue();
  return {
    ...casePayload(form, original.sucursalId),
    grupoId,
    ...(grupo ? { grupo } : {}),
    correlativo: original.correlativo,
    version: original.version,
    noAsistenciaFinanciera: editedText(
      value.noAsistenciaFinanciera,
      original.noAsistenciaFinanciera,
    ),
    juzgado: editedText(value.juzgado, original.juzgado),
    noExpediente: editedText(value.noExpediente, original.noExpediente),
    noProceso: editedText(value.noProceso, original.noProceso ?? null),
    fechaPresentacionDemanda: editedText(
      value.fechaPresentacionDemanda,
      original.fechaPresentacionDemanda,
    ),
  };
}
export function personUpdate(
  form: ReturnType<typeof defendantForm>,
  original: DemandadoDto,
  financial: boolean,
): DemandadoActualizacion {
  if (!compatibleBases(original))
    throw new Error(
      'No se puede guardar: hay bases financieras desconocidas o incompatibles. No se convertirán en cero.',
    );
  if (form.invalid || !validVersion(original.version))
    throw new Error('Revise los campos del demandado y su versión.');
  const value = form.getRawValue();
  if (financial && baseKeys.some((key) => !moneyPattern.test(value[key])))
    throw new Error('Complete las seis conceptos con hasta dos decimales.');
  if (value.montoDemanda !== '' && !moneyPattern.test(value.montoDemanda))
    throw new Error('Revise el monto de demanda.');
  return {
    casoId: original.casoId,
    version: original.version,
    nombre: value.nombre === original.nombre ? original.nombre : value.nombre.trim(),
    montoDemanda: original.montoDemanda,
    costasProcesales: financial ? Number(value.costasProcesales) : original.costasProcesales,
    capital: financial ? Number(value.capital) : original.capital,
    gastosAdministrativos: financial
      ? Number(value.gastosAdministrativos)
      : original.gastosAdministrativos,
    mora: financial ? Number(value.mora) : original.mora,
    gastosCobranza: financial ? Number(value.gastosCobranza) : original.gastosCobranza,
    edictos: financial ? Number(value.edictos) : original.edictos,
    origenDatos: original.origenDatos,
    referenciaOrigen: original.referenciaOrigen,
  };
}
export function changesBases(payload: DemandadoActualizacion, original: DemandadoDto) {
  return baseKeys.some((key) => payload[key] !== original[key]);
}
