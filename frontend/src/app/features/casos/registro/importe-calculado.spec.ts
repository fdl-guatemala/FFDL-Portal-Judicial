import { TestBed } from '@angular/core/testing';
import { DemandadoForm } from './demandado-form';
import { costasProcesalesCalculadas, montoCalculado } from './importe-calculado';
import { caseForm, defendantForm, defendantPayload, casePayload } from './registro-form';
import { feature } from '../casos.config';
const conceptos = {
  capital: '5000',
  gastosAdministrativos: '300',
  mora: '400',
  gastosCobranza: '200',
  edictos: '100',
  costasProcesales: '500',
};
describe('Reglas de presentación del registro', () => {
  it('suma seis conceptos en centavos y excluye saldo y metadatos', () => {
    expect(
      montoCalculado({
        ...conceptos,
        saldoSistema: '99999',
        montoDemanda: '1',
        origenDatos: 'FOXPRO',
      }),
    ).toBe('6500.00');
    expect(montoCalculado({ ...conceptos, costasProcesales: '750' })).toBe('6750.00');
    expect(montoCalculado({ ...conceptos, costasProcesales: '0' })).toBe('6000.00');
    expect(
      montoCalculado({
        capital: '0.1',
        gastosAdministrativos: '0.2',
        mora: '0',
        gastosCobranza: '0',
        edictos: '0',
        costasProcesales: '0',
      }),
    ).toBe('0.30');
  });
  it('no transforma importes desconocidos o inválidos en cero ni desborda', () => {
    for (const value of ['', null, '-1', '1.234'])
      expect(montoCalculado({ ...conceptos, capital: value })).toBe('');
    expect(montoCalculado({ ...conceptos, capital: '9999999999.99' })).toBe('');
  });
  it('calcula las costas sobre saldo con mínimo de 500 y redondeo a dos decimales', () => {
    expect(
      costasProcesalesCalculadas({
        capital: '4999.99',
        gastosAdministrativos: '0',
        mora: '0',
      }),
    ).toBe('500.00');
    expect(
      costasProcesalesCalculadas({
        capital: '5000',
        gastosAdministrativos: '0',
        mora: '0',
      }),
    ).toBe('500.00');
    expect(
      costasProcesalesCalculadas({
        capital: '5000.05',
        gastosAdministrativos: '0',
        mora: '0',
      }),
    ).toBe('500.01');
    expect(costasProcesalesCalculadas({ capital: '', gastosAdministrativos: '0', mora: '0' })).toBe(
      '',
    );
  });
  it('costas 500 iniciales, total sin ingreso manual y origen oculto', () => {
    const form = defendantForm();
    form.patchValue({ ...conceptos, nombre: 'Persona', montoDemanda: '1', origenDatos: 'FOXPRO' });
    const fixture = TestBed.createComponent(DemandadoForm);
    fixture.componentRef.setInput('form', form);
    fixture.componentRef.setInput('prefix', 'prueba-');
    fixture.detectChanges();
    const calculated = fixture.nativeElement.querySelector(
      '#prueba-monto-calculado',
    ) as HTMLInputElement;
    expect(calculated.readOnly).toBe(true);
    expect(form.controls.costasProcesales.value).toBe('570.00');
    expect(calculated.value).toBe('6720.00');
    expect(defendantPayload(form).costasProcesales).toBeNull();
    expect(fixture.nativeElement.textContent).not.toContain('Origen de datos');
    form.controls.costasProcesales.markAsDirty();
    form.controls.costasProcesales.setValue('750');
    fixture.detectChanges();
    expect(calculated.value).toBe('6900.00');
    const payload = defendantPayload(form);
    expect(payload.costasProcesales).toBe(750);
    expect(payload).not.toHaveProperty('montoDemanda');
    expect(payload).not.toHaveProperty('gastosCobranza');
    expect(payload.origenDatos).toBeNull();
  });
  it('demanda presentada por defecto, cancelado y transacción debajo de con lugar, correlativo omitido', () => {
    const form = caseForm();
    expect(form.controls.demandaPresentada.value).toBe(true);
    expect(form.controls.cancelado.value).toBe(false);
    expect(form.controls.transaccion.value).toBe(false);
    const flags = feature.fields
      .filter((field) => field.type === 'checkbox')
      .map((field) => field.key);
    expect(flags.slice(flags.indexOf('conLugar') + 1, flags.indexOf('conLugar') + 3)).toEqual([
      'cancelado',
      'transaccion',
    ]);
    form.patchValue({
      correlativo: 990001,
      demandaPresentada: false,
      noExpediente: 'EXP',
      noProceso: 'PRO',
    });
    const payload = casePayload(form, 1);
    expect(payload.correlativo).toBeUndefined();
    expect(payload.demandaPresentada).toBe(false);
    expect(payload.noExpediente).toBe('EXP');
    expect(payload.noProceso).toBe('PRO');
  });
});
