// Vista previa en centavos enteros. La cifra persistida siempre la calcula Spring Boot.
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
  let baseCentavos = 0n;
  for (const key of basesCostasProcesales) {
    const texto = String(value[key] ?? '');
    if (!/^\d{1,10}(\.\d{1,2})?$/.test(texto)) return '';
    const [entero, decimal = ''] = texto.split('.');
    baseCentavos += BigInt(entero) * 100n + BigInt(decimal.padEnd(2, '0'));
  }
  if (baseCentavos > 999999999999n) return '';
  const porcentajeCentavos = (baseCentavos + 5n) / 10n;
  const costasCentavos = porcentajeCentavos > 50000n ? porcentajeCentavos : 50000n;
  return `${costasCentavos / 100n}.${String(costasCentavos % 100n).padStart(2, '0')}`;
}

export function montoCalculado(value: Record<string, unknown>): string {
  let centavos = 0n;
  for (const key of conceptosDemanda) {
    const texto = String(value[key] ?? '');
    if (!/^\d{1,10}(\.\d{1,2})?$/.test(texto)) return '';
    const [entero, decimal = ''] = texto.split('.');
    centavos += BigInt(entero) * 100n + BigInt(decimal.padEnd(2, '0'));
  }
  if (centavos > 999999999999n) return '';
  return `${centavos / 100n}.${String(centavos % 100n).padStart(2, '0')}`;
}
