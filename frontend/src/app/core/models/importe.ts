import type { ValidatorFn } from '@angular/forms';

export const maximoCentavos = 999999999999n;
const patronImporte = /^(-?)(\d{1,10})(?:\.(\d{1,2}))?$/;

export function centavos(value: unknown, permitirNegativos = false): bigint | null {
  if (typeof value !== 'string' && typeof value !== 'number') return null;
  const partes = patronImporte.exec(String(value));
  if (!partes || (partes[1] && !permitirNegativos)) return null;
  const [, signo, entero, decimal = ''] = partes;
  const importe = BigInt(entero) * 100n + BigInt(decimal.padEnd(2, '0'));
  return signo ? -importe : importe;
}

export function importeDesdeCentavos(valor: bigint): string {
  const negativo = valor < 0n;
  const magnitud = negativo ? -valor : valor;
  return `${negativo ? '-' : ''}${magnitud / 100n}.${String(magnitud % 100n).padStart(2, '0')}`;
}

export function money(permitirNegativos = false): ValidatorFn {
  return ({ value }) =>
    value === '' || value === null || centavos(value, permitirNegativos) !== null
      ? null
      : { money: true };
}
