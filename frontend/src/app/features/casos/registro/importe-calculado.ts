import { centavos, importeDesdeCentavos, maximoCentavos } from '../../../core/models/importe';

// Vista previa en centavos enteros. La cifra persistida siempre la calcula Spring Boot.
export const gastosCobranzaAltaManual = '350.00';

export const conceptosDemanda = [
  'capital',
  'gastosAdministrativos',
  'mora',
  'gastosCobranza',
  'edictos',
  'costasProcesales',
] as const;
const basesCostasProcesales = ['capital', 'gastosAdministrativos', 'mora'] as const;

export function costasProcesalesCalculadas(value: Record<string, unknown>): string {
  const baseCentavos = sumarCentavos(value, basesCostasProcesales);
  if (baseCentavos === null) return '';
  const porcentajeCentavos = (baseCentavos + 5n) / 10n;
  const costasCentavos = porcentajeCentavos > 50000n ? porcentajeCentavos : 50000n;
  return importeDesdeCentavos(costasCentavos);
}

export function montoCalculado(value: Record<string, unknown>): string {
  const total = sumarCentavos(value, conceptosDemanda);
  return total === null ? '' : importeDesdeCentavos(total);
}

function sumarCentavos(value: Record<string, unknown>, conceptos: readonly string[]): bigint | null {
  let total = 0n;
  for (const key of conceptos) {
    const importe = centavos(value[key]);
    if (importe === null) return null;
    total += importe;
  }
  return total <= maximoCentavos ? total : null;
}
