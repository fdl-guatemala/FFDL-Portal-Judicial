import { caseForm, casePayload } from './registro-form';
import { fillCase, caseUpdate } from '../edicion/edicion-form';
import { registrationFixture } from './registro.testing';
import { feature } from '../casos.config';

describe('Contrato de fecha de traslado opcional H2A.1', () => {
  it('serializa ausencia como null sin sustituirla por presentación de demanda', () => {
    const form = caseForm();
    form.controls.sucursalId.setValue(1);
    form.controls.fechaPresentacionDemanda.setValue('2026-11-10');
    expect(form.valid).toBe(true);
    expect(casePayload(form, 1).fechaTrasladoJuridico).toBeNull();
    expect(casePayload(form, 1).fechaPresentacionDemanda).toBe('2026-11-10');
  });
  it('conserva fechas válidas y rechaza fechas imposibles, ambiguas o texto', () => {
    const form = caseForm();
    form.controls.sucursalId.setValue(1);
    form.controls.fechaTrasladoJuridico.setValue('2024-02-29');
    expect(form.valid).toBe(true);
    expect(casePayload(form, 1).fechaTrasladoJuridico).toBe('2024-02-29');
    for (const date of ['2026-02-30', '01/02/2026', 'sin fecha', '   ']) {
      form.controls.fechaTrasladoJuridico.setValue(date);
      expect(form.controls.fechaTrasladoJuridico.hasError('date')).toBe(true);
    }
    form.controls.fechaTrasladoJuridico.setValue('');
    expect(form.valid).toBe(true);
  });
  it('precarga null, permite completarlo y borrarlo sin cambiar identidad o versión', () => {
    const original = { ...registrationFixture.caso, fechaTrasladoJuridico: null };
    const form = caseForm();
    fillCase(form, original);
    expect(form.controls.fechaTrasladoJuridico.value).toBe('');
    expect(caseUpdate(form, original).fechaTrasladoJuridico).toBeNull();
    form.controls.fechaTrasladoJuridico.setValue('2026-11-17');
    const update = caseUpdate(form, original);
    expect(update.fechaTrasladoJuridico).toBe('2026-11-17');
    expect(update.sucursalId).toBe(original.sucursalId);
    expect(update.correlativo).toBe(original.correlativo);
    expect(update.version).toBe(original.version);
    fillCase(form, { ...original, fechaTrasladoJuridico: '2026-11-17' });
    form.controls.fechaTrasladoJuridico.setValue('');
    expect(caseUpdate(form, original).fechaTrasladoJuridico).toBeNull();
    form.controls.fechaTrasladoJuridico.setValue('2026-02-30');
    expect(() => caseUpdate(form, original)).toThrow();
  });
  it('declara el campo opcional en la configuración compartida', () => {
    expect(feature.fields.find((f) => f.key === 'fechaTrasladoJuridico')?.required).toBe(false);
  });
});
