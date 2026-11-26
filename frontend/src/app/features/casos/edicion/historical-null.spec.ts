import { caseForm, casePayload } from '../registro/registro-form';
import { fillCase, caseUpdate } from './edicion-form';
import { registrationFixture } from '../registro/registro.testing';

describe('H2A.9 marcas históricas', () => {
  it('una respuesta antigua sin transacción conserva información desconocida', () => {
    const original = { ...registrationFixture.caso };delete original.transaccion;
    const form = caseForm(true);fillCase(form, original);
    expect(caseUpdate(form, original).transaccion).toBeNull();
  });
  it.each([true, false, null])('conserva %s en el payload JSON de edición', (value) => {
    const form = caseForm(true);
    const original = { ...registrationFixture.caso, cancelado: value, transaccion: value, estadoId: null };
    fillCase(form, original);
    const payload = JSON.parse(JSON.stringify(caseUpdate(form, original)));
    expect(payload.cancelado).toBe(value);
    expect(payload.transaccion).toBe(value);
    expect(payload.estadoId).toBeNull();
    expect(payload.version).toBe(original.version);
  });
  it('puede cambiar Sí/No a Sin información sin cambiar otros datos', () => {
    const form = caseForm(true);const original = { ...registrationFixture.caso, cancelado: true, transaccion: false };
    fillCase(form, original);form.controls.cancelado.setValue(null);form.controls.transaccion.setValue(null);
    const payload = caseUpdate(form, original);
    expect(payload.cancelado).toBeNull();expect(payload.transaccion).toBeNull();
    expect(payload.sucursalId).toBe(original.sucursalId);expect(payload.correlativo).toBe(original.correlativo);
  });
  it('conserva defaults y validaciones de registros nuevos', () => {
    const form = caseForm();form.controls.sucursalId.setValue(1);
    expect(casePayload(form, 1).cancelado).toBe(false);expect(casePayload(form, 1).transaccion).toBe(false);
    expect(form.controls.demandaPresentada.value).toBe(true);
    form.controls.cancelado.setValue(null);expect(form.valid).toBe(false);
    form.controls.cancelado.setValue(false);form.controls.fechaPresentacionDemanda.setValue('2026-02-30');expect(form.valid).toBe(false);
  });
});
