import { TestBed } from '@angular/core/testing';
import { provideHttpClient, withInterceptors } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { vi } from 'vitest';
import { ActuacionContexto, ActuacionEditor } from './actuacion-editor';
import { Session } from '../../core/services/session';
import { TestSession } from '../../core/services/session.testing';
import { apiErrorInterceptor } from '../../core/http/api-error';
import { registrationFixture } from '../casos/registro/registro.testing';
import { validDate } from './actuacion-form';

const caso = registrationFixture.caso,
  person = registrationFixture.demandados[0];
const original = {
  id: 30,
  casoId: caso.id,
  demandadoId: null,
  fecha: '2026-11-01',
  descripcion: 'Original',
  usuarioId: 8,
  version: 4,
};

describe('Gestión real de actuaciones 3G', () => {
  let http: HttpTestingController;
  function setup(
    context: Partial<ActuacionContexto> = {},
    role = 'Admin',
    sucursalId: number | null = null,
  ) {
    TestBed.configureTestingModule({
      providers: [
        provideHttpClient(withInterceptors([apiErrorInterceptor])),
        provideHttpClientTesting(),
        { provide: Session, useExisting: TestSession },
      ],
    });
    http = TestBed.inject(HttpTestingController);
    const session = TestBed.inject(TestSession);
    session.profile.set({ ...session.profile(), rol: role, sucursalId });
    const f = TestBed.createComponent(ActuacionEditor);
    f.componentRef.setInput('context', { caso, person: null, people: [person], ...context });
    f.detectChanges();
    const e = f.componentInstance;
    vi.spyOn(e.confirm(), 'open').mockImplementation(() => undefined);
    Object.defineProperty(e.confirm().dialog().nativeElement, 'close', {
      value: vi.fn(),
      configurable: true,
    });
    return { f, e, session };
  }
  function fill(e: ActuacionEditor) {
    e.form.patchValue({ fecha: '2026-11-04', descripcion: 'Borrador' });
  }
  async function submit(e: ActuacionEditor) {
    const pending = e.requestSave();
    e.answer(true);
    await pending;
  }
  function load(demandadoId: number | null = null) {
    http.expectOne('/api/actuaciones/30').flush({ ...original, demandadoId });
  }
  afterEach(() => {
    http?.verify({ ignoreCancelled: true });
    TestBed.resetTestingModule();
  });

  it('asocia errores específicos a fecha y descripción sin alterar sus validadores', async () => {
    const { e, f } = setup();
    const root = f.nativeElement as HTMLElement;
    expect(root.querySelector('.field small')).toBeNull();
    await e.requestSave();
    f.detectChanges();
    const date = root.querySelector<HTMLInputElement>('input[type="date"]')!;
    const description = root.querySelector<HTMLTextAreaElement>('textarea')!;
    for (const control of [date, description]) {
      expect(control.getAttribute('aria-required')).toBe('true');
      expect(control.getAttribute('aria-invalid')).toBe('true');
      const errorId = control.getAttribute('aria-describedby')!;
      expect(root.querySelector(`[id="${errorId}"]`)?.textContent).toContain('Ingresa');
    }
    expect(root.textContent).toContain('Ingresa la fecha de actuación.');
    expect(root.textContent).toContain('Ingresa la descripción de la actuación.');
    expect(e.form.invalid).toBe(true);
    http.expectNone(() => true);
  });

  it('mantiene el alcance inicial y asocia el error existente al selector individual', async () => {
    const { e, f } = setup();
    f.componentRef.setInput('page', true);
    f.detectChanges();
    expect(e.individualMode()).toBe(false);
    fill(e);
    e.setIndividual(true);
    await e.requestSave();
    f.detectChanges();
    const root = f.nativeElement as HTMLElement;
    expect(root.querySelector('select')?.getAttribute('aria-describedby')).toBe('actuation-feedback');
    expect(root.querySelector('#actuation-feedback [role="alert"]')?.textContent)
      .toContain('Seleccione un demandado del expediente.');
    expect(root.querySelector('.actuation-confirm')).toBeTruthy();
    expect(e.form.controls.demandadoId.value).toBeNull();
    http.expectNone(() => true);
  });

  for (const individual of [false, true]) {
    it(
      'crea actuación ' + (individual ? 'individual fija' : 'general') + ' con contrato exacto',
      async () => {
        const { e, session } = setup(individual ? { person } : {});
        fill(e);
        if (individual) e.form.controls.demandadoId.setValue(999); // Context takes precedence.
        const saved = vi.fn();
        e.saved.subscribe(saved);
        await submit(e);
        const r = http.expectOne('/api/actuaciones');
        expect(r.request.method).toBe('POST');
        expect(r.request.body).toEqual({
          casoId: caso.id,
          demandadoId: individual ? person.id : null,
          fecha: '2026-11-04',
          descripcion: 'Borrador',
        });
        r.flush({ ...original, ...r.request.body, version: 0, usuarioId: session.profile().id });
        expect(saved).toHaveBeenCalledOnce();
        expect(e.success()).toBe(true);
      },
    );
  }
  it('crea individual seleccionada desde el expediente', async () => {
    const { e } = setup();
    fill(e);
    e.form.controls.demandadoId.setValue(person.id);
    await submit(e);
    const r = http.expectOne('/api/actuaciones');
    expect(r.request.body.demandadoId).toBe(person.id);
    r.flush({}, { status: 400, statusText: 'Error' });
  });
  for (const id of [999, -1, 0]) {
    it('rechaza demandado ajeno o inválido ' + id, async () => {
      const { e } = setup();
      fill(e);
      e.form.controls.demandadoId.setValue(id);
      await e.requestSave();
      http.expectNone(() => true);
      expect(e.error()).toContain('demandado');
    });
  }
  it('solo ofrece general si no se pudo cargar el listado', async () => {
    const { e, f } = setup({ people: null });
    fill(e);
    f.detectChanges();
    expect(f.nativeElement.querySelectorAll('option').length).toBe(1);
    e.form.controls.demandadoId.setValue(person.id);
    await e.requestSave();
    http.expectNone(() => true);
  });
  for (const demandadoId of [null, person.id]) {
    it('edita fecha y descripción conservando asociación y versión ' + demandadoId, async () => {
      const { e, f } = setup({ person, actuacionId: 30 });
      load(demandadoId);
      f.detectChanges();
      fill(e);
      e.form.controls.demandadoId.setValue(999);
      await submit(e);
      const r = http.expectOne('/api/actuaciones/30');
      expect(r.request.method).toBe('PUT');
      expect(r.request.body).toEqual({
        casoId: caso.id,
        demandadoId,
        fecha: '2026-11-04',
        descripcion: 'Borrador',
        version: 4,
      });
      r.flush({ ...original, ...r.request.body, version: 5 });
      expect(e.success()).toBe(true);
    });
  }
  it('advierte del alcance general en ficha individual y en confirmación', async () => {
    const { e, f } = setup({ person, actuacionId: 30 });
    load();
    f.detectChanges();
    expect(f.nativeElement.textContent).toContain('todas las fichas donde aparezca');
    fill(e);
    const pending = e.requestSave();
    expect(e.dialogMessage()).toContain('todas las fichas');
    e.answer(false);
    await pending;
    expect(e.form.controls.descripcion.value).toBe('Borrador');
    http.expectNone((r) => r.method === 'PUT');
  });
  it('no emite PUT sin cambios', async () => {
    const { e } = setup({ actuacionId: 30 });
    load();
    await e.requestSave();
    http.expectNone(() => true);
  });
  for (const rol of [
    'Admin',
    'Asistente',
    'Asesor legal',
    'Gerente de sucursal',
    'Jefe de operaciones',
    'Gerencia general',
    'Auditoria',
    'Desconocido',
  ]) {
    it('refleja permiso de escritura de ' + rol, async () => {
      const { e } = setup({}, rol, caso.sucursalId);
      fill(e);
      const allowed = ['Admin', 'Asistente', 'Asesor legal'].includes(rol);
      expect(e.available()).toBe(allowed);
      if (!allowed) {
        await e.requestSave();
        http.expectNone(() => true);
      }
    });
  }
  for (const branch of [null, 999]) {
    it('no permite escritura operativa con sucursal ' + branch, async () => {
      const { e } = setup({}, 'Asistente', branch);
      fill(e);
      await e.requestSave();
      expect(e.available()).toBe(false);
      http.expectNone(() => true);
    });
  }
  it('rechaza contexto individual incompatible antes de consultar', () => {
    const { e } = setup({ person: { ...person, casoId: 999 }, actuacionId: 30 });
    expect(e.available()).toBe(false);
    http.expectNone(() => true);
  });
  for (const response of [
    { ...original, casoId: 999 },
    { ...original, demandadoId: 999 },
    { ...original, version: null },
  ]) {
    it('no habilita edición para lectura incompatible ' + JSON.stringify(response), () => {
      const { e } = setup({ person, actuacionId: 30 });
      http.expectOne('/api/actuaciones/30').flush(response);
      expect(e.original()).toBeNull();
      expect(e.blocked()).toBe(true);
    });
  }
  for (const date of ['', '2026-02-30', '2025-02-29', 'texto']) {
    it('rechaza fecha inválida ' + date, async () => {
      const { e } = setup();
      fill(e);
      e.form.controls.fecha.setValue(date);
      await e.requestSave();
      expect(e.form.invalid).toBe(true);
      http.expectNone(() => true);
    });
  }
  it('acepta calendario bisiesto sin conversión de zona horaria', () => {
    expect(validDate('2024-02-29')).toBe(true);
    expect(validDate('0000-01-01')).toBe(false);
  });
  it('rechaza descripción de espacios', async () => {
    const { e } = setup();
    fill(e);
    e.form.controls.descripcion.setValue(' \n ');
    await e.requestSave();
    http.expectNone(() => true);
  });
  it('rechaza confirmación si cambiaron los campos', async () => {
    const { e } = setup();
    fill(e);
    const pending = e.requestSave();
    e.form.controls.descripcion.setValue('Otro');
    e.answer(true);
    await pending;
    http.expectNone(() => true);
  });
  it('impide envíos duplicados durante confirmación y solicitud pendiente', async () => {
    const { e } = setup();
    fill(e);
    const pending = e.requestSave();
    await e.requestSave();
    e.answer(true);
    await pending;
    await e.requestSave();
    expect(e.confirm().open).toHaveBeenCalledOnce();
    const r = http.expectOne('/api/actuaciones');
    expect(e.canLeave()).toBe(false);
    r.flush({}, { status: 400, statusText: 'Error' });
  });
  for (const status of [400, 403, 404, 409, 500]) {
    it('conserva borrador y versión tras PUT HTTP ' + status, async () => {
      const { e } = setup({ actuacionId: 30 });
      load();
      fill(e);
      await submit(e);
      http
        .expectOne('/api/actuaciones/30')
        .flush({ error: 'respuesta privada' }, { status, statusText: 'Error' });
      expect(e.form.controls.descripcion.value).toBe('Borrador');
      expect(e.original()?.version).toBe(4);
      if (status < 409) expect(e.error()).toContain('respuesta privada');
      else expect(e.error()).toBeTruthy();
      expect(e.conflict()).toBe(status === 409);
      expect(e.uncertain()).toBe(status === 500);
      if (status >= 409) {
        await e.requestSave();
        http.expectNone(() => true);
      }
    });
  }
  it('POST incierto conserva borrador, permite revisar y nunca reenvía', async () => {
    const { e } = setup();
    fill(e);
    await submit(e);
    http.expectOne('/api/actuaciones').error(new ProgressEvent('error'));
    expect(e.uncertain()).toBe(true);
    expect(e.error()).toContain('no confirma');
    const review = vi.fn();
    e.review.subscribe(review);
    e.review.emit();
    expect(review).toHaveBeenCalledOnce();
    await e.requestSave();
    expect(e.form.controls.descripcion.value).toBe('Borrador');
    http.expectNone(() => true);
  });
  it('una respuesta de éxito no verificable produce resultado incierto', async () => {
    const { e } = setup();
    fill(e);
    await submit(e);
    http.expectOne('/api/actuaciones').flush({ ...original, casoId: 999 });
    expect(e.uncertain()).toBe(true);
    expect(e.success()).toBe(false);
  });
  it('consulta tras 409 sin reemplazar borrador y exige descarte expreso', async () => {
    const { e } = setup({ actuacionId: 30 });
    load();
    fill(e);
    await submit(e);
    http.expectOne('/api/actuaciones/30').flush({}, { status: 409, statusText: 'Conflict' });
    e.consultCurrent();
    http
      .expectOne('/api/actuaciones/30')
      .flush({ ...original, version: 7, descripcion: 'Servidor' });
    expect(e.form.controls.descripcion.value).toBe('Borrador');
    expect(e.original()?.version).toBe(4);
    let pending = e.useCurrent();
    e.answer(false);
    await pending;
    expect(e.form.controls.descripcion.value).toBe('Borrador');
    pending = e.useCurrent();
    e.answer(true);
    await pending;
    expect(e.form.controls.descripcion.value).toBe('Servidor');
    expect(e.original()?.version).toBe(7);
    expect(e.conflict()).toBe(false);
  });
  it('fallo de consulta actual conserva borrador y conflicto', async () => {
    const { e } = setup({ actuacionId: 30 });
    load();
    fill(e);
    await submit(e);
    http.expectOne('/api/actuaciones/30').flush({}, { status: 409, statusText: 'Conflict' });
    e.consultCurrent();
    http.expectOne('/api/actuaciones/30').flush({}, { status: 403, statusText: 'Forbidden' });
    expect(e.form.controls.descripcion.value).toBe('Borrador');
    expect(e.conflict()).toBe(true);
  });
  it('rechaza cargar instantánea con asociaciones diferentes', () => {
    const { e } = setup({ actuacionId: 30 });
    load();
    fill(e);
    e.consultCurrent();
    http.expectOne('/api/actuaciones/30').flush({ ...original, demandadoId: person.id });
    expect(e.current()).toBeNull();
    expect(e.form.controls.descripcion.value).toBe('Borrador');
  });
  it('confirma abandono y activa beforeunload con cambios', async () => {
    const { e } = setup();
    fill(e);
    const event = new Event('beforeunload', { cancelable: true });
    e.beforeUnload(event as BeforeUnloadEvent);
    expect(event.defaultPrevented).toBe(true);
    const pending = e.canLeave();
    e.answer(false);
    expect(await pending).toBe(false);
  });
  it('cambio de identidad invalida confirmación pendiente', async () => {
    const { e, f, session } = setup();
    fill(e);
    const pending = e.requestSave();
    session.profile.set({ ...session.profile(), id: 999 });
    f.detectChanges();
    await pending;
    expect(e.form.controls.descripcion.value).toBe('');
    http.expectNone(() => true);
  });
  it('cancela petición al destruir y limpia borrador', async () => {
    const { e, f } = setup();
    fill(e);
    await submit(e);
    const r = http.expectOne('/api/actuaciones');
    f.destroy();
    expect(r.cancelled).toBe(true);
    expect(e.form.controls.descripcion.value).toBe('');
  });
  it('ignora respuesta tardía antes de procesar cambio de identidad', async () => {
    const { e, f, session } = setup();
    fill(e);
    await submit(e);
    const r = http.expectOne('/api/actuaciones');
    const saved = vi.fn();
    e.saved.subscribe(saved);
    session.profile.set({ ...session.profile(), id: 999 });
    r.flush({ ...original, fecha: '2026-11-04', descripcion: 'Borrador' });
    expect(saved).not.toHaveBeenCalled();
    f.detectChanges();
    expect(e.form.controls.descripcion.value).toBe('');
  });
  it('cambio de contexto invalida escritura tardía y cancela la operación anterior', async () => {
    const { e, f } = setup();
    fill(e);
    await submit(e);
    const r = http.expectOne('/api/actuaciones');
    const saved = vi.fn();
    e.saved.subscribe(saved);
    f.componentRef.setInput('context', { caso: { ...caso, id: 81 }, person: null, people: [] });
    r.flush({ ...original, fecha: '2026-11-04', descripcion: 'Borrador' });
    expect(saved).not.toHaveBeenCalled();
    f.detectChanges();
    expect(e.form.controls.descripcion.value).toBe('');
    expect(e.submitting()).toBe(false);
  });
  it('cancela lectura pendiente al cambiar contexto y no muestra datos anteriores', () => {
    const { e, f } = setup({ actuacionId: 30 });
    const r = http.expectOne('/api/actuaciones/30');
    f.componentRef.setInput('context', { caso: { ...caso, id: 81 }, person: null, people: [] });
    f.detectChanges();
    expect(r.cancelled).toBe(true);
    expect(e.original()).toBeNull();
    expect(e.loading()).toBe(false);
  });
  it('rechaza versión que excede la precisión segura de JavaScript', () => {
    const { e } = setup({ actuacionId: 30 });
    http
      .expectOne('/api/actuaciones/30')
      .flush({ ...original, version: Number.MAX_SAFE_INTEGER + 1 });
    expect(e.original()).toBeNull();
    expect(e.blocked()).toBe(true);
  });
  it('un ID de edición inválido nunca se convierte en creación', async () => {
    const { e } = setup({ actuacionId: 0 }); fill(e); await e.requestSave();
    expect(e.blocked()).toBe(true); http.expectNone(() => true);
  });
});
