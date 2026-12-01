import { TestBed } from '@angular/core/testing';
import { provideHttpClient, withInterceptors } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ActivatedRoute, Router, convertToParamMap, provideRouter } from '@angular/router';
import { BehaviorSubject, of } from 'rxjs';
import { vi } from 'vitest';
import { RecordEditor } from './record-editor';
import { Session } from '../../../core/services/session';
import { TestSession } from '../../../core/services/session.testing';
import { RegistroCatalogos } from '../../../core/services/registro-catalogos';
import { apiErrorInterceptor } from '../../../core/http/api-error';
import { catalogueFixture, registrationFixture } from '../registro/registro.testing';
import { DemandadoDto } from '../../../core/models/expediente-api';
import { DemandadoActualizacion } from '../../../core/models/edicion-api';
import { baseKeys, caseUpdate, personUpdate } from './edicion-form';

const caso = {
  ...registrationFixture.caso,
  grupoId: 20,
  version: 4,
  noAsistenciaFinanciera: '',
  juzgado: ' Juzgado histórico ',
};
const person = {
  ...registrationFixture.demandados[0],
  version: 7,
  saldoSistema: null,
  gastosCobranza: 10,
  costasProcesales: 33,
  totalCobrar: null,
  origenDatos: 'LEGACY',
  referenciaOrigen: 'REF-90',
};
describe('Edición real 3F (HTTP simulado)', () => {
  let http: HttpTestingController;
  let params: BehaviorSubject<ReturnType<typeof convertToParamMap>>;
  function setup(individual = false, role = 'Admin', sucursalId: number | null = null) {
    params = new BehaviorSubject(
      convertToParamMap(individual ? { casoId: '80', demandadoId: '90' } : { id: '80' }),
    );
    TestBed.configureTestingModule({
      providers: [
        provideRouter([]),
        provideHttpClient(withInterceptors([apiErrorInterceptor])),
        provideHttpClientTesting(),
        { provide: Session, useExisting: TestSession },
        { provide: RegistroCatalogos, useValue: { load: () => of(catalogueFixture) } },
        {
          provide: ActivatedRoute,
          useValue: {
            paramMap: params,
            snapshot: { data: { individual }, paramMap: params.value },
          },
        },
      ],
    });
    const session = TestBed.inject(TestSession);
    session.profile.set({ ...session.profile(), rol: role, sucursalId });
    http = TestBed.inject(HttpTestingController);
    vi.spyOn(TestBed.inject(Router), 'navigateByUrl').mockResolvedValue(true);
    const fixture = TestBed.createComponent(RecordEditor);
    fixture.detectChanges();
    const form = fixture.componentInstance;
    vi.spyOn(form.confirm()!, 'open').mockImplementation(() => undefined);
    Object.defineProperty(form.confirm()!.dialog().nativeElement, 'close', {
      value: vi.fn(),
      configurable: true,
    });
    return { fixture, form, session };
  }
  function load(individual = false, defendant: DemandadoDto = person) {
    if (individual) http.expectOne('/api/demandados/90').flush(defendant);
    http.expectOne('/api/casos/80').flush(caso);
  }
  it('conserva NULL al abrir y guardar y ofrece tres opciones accesibles para cada marca', async () => {
    const { form, fixture } = setup();
    const historical = { ...caso, cancelado: null, transaccion: null, estadoId: null };
    http.expectOne('/api/casos/80').flush(historical);
    fixture.detectChanges();
    for (const key of ['cancelado', 'transaccion'] as const) {
      expect(form.caseForm.controls[key].value).toBeNull();
      const select = fixture.nativeElement.querySelector('#edit-' + key) as HTMLSelectElement;
      expect(Array.from(select.options).map(o => o.text)).toEqual(['Sin información', 'Sí', 'No']);
      expect(select.selectedOptions[0].text).toBe('Sin información');
      expect(fixture.nativeElement.querySelector('label[for="edit-' + key + '"]')).toBeTruthy();
    }
    expect(form.serverCaseValue(historical, 'estadoId')).toBe('Sin información');
    form.caseForm.controls.noProceso.setValue('CAMBIO-SINTETICO');
    await form.requestSave();
    const req = http.expectOne('/api/casos/80');
    expect(req.request.body.cancelado).toBeNull();
    expect(req.request.body.transaccion).toBeNull();
    expect(req.request.body.estadoId).toBeNull();
    expect(req.request.body.version).toBe(caso.version);
    req.flush({ ...historical, noProceso: 'CAMBIO-SINTETICO', version: caso.version + 1 });
  });
  it('edita un expediente con traslado null y envía null si permanece ausente', async () => {
    const { form } = setup();
    http.expectOne('/api/casos/80').flush({ ...caso, fechaTrasladoJuridico: null });
    expect(form.caseForm.controls.fechaTrasladoJuridico.value).toBe('');
    form.caseForm.controls.noProceso.setValue('CAMBIO-SINTETICO');
    await form.requestSave();
    const request = http.expectOne('/api/casos/80');
    expect(request.request.body.fechaTrasladoJuridico).toBeNull();
    expect(request.request.body.version).toBe(caso.version);
    request.flush({ ...caso, fechaTrasladoJuridico: null, noProceso: 'CAMBIO-SINTETICO', version: caso.version + 1 });
  });
  function enable(form: RecordEditor) {
    form.toggleFinancial({ target: { checked: true } } as unknown as Event);
  }
  afterEach(() => {
    try {
      http?.verify({ ignoreCancelled: true });
    } finally {
      TestBed.resetTestingModule();
    }
  });

  it('precarga todos los campos del caso y bloquea su sucursal', () => {
    const { fixture, form } = setup();
    load();
    fixture.detectChanges();
    expect(form.caseForm.getRawValue().juzgado).toBe(' Juzgado histórico ');
    expect(form.caseForm.controls.sucursalId.disabled).toBe(true);
    expect(form.caseForm.getRawValue().correlativo).toBe(caso.correlativo);
    expect(form.hasChanges()).toBe(false);
    expect(fixture.nativeElement.textContent).toContain('Datos bloqueados');
    expect(fixture.nativeElement.textContent).not.toContain('Operación simulada');
  });
  it('envía un PUT completo con versión original y relaciones inmutables', async () => {
    const { form } = setup();
    load();
    form.caseForm.controls.noProceso.setValue('NP-1');
    form.caseForm.controls.sucursalId.setValue(999);
    await form.requestSave();
    await form.requestSave();
    const request = http.expectOne('/api/casos/80');
    const { id, actualizadoEn, ...expected } = caso;
    expect(request.request.method).toBe('PUT');
    expect(request.request.body).toEqual({ ...expected, noProceso: 'NP-1' });
    expect(form.record()?.caso.version).toBe(4);
    request.flush({ ...caso, noProceso: 'NP-1', version: 5 });
    expect(form.record()?.caso.version).toBe(5);
    expect(TestBed.inject(Router).navigateByUrl).toHaveBeenCalledWith('/casos/registrados/80');
    http.expectNone((r) => r.method !== 'GET');
  });
  it('precarga demandado con bases bloqueadas y derivados históricos desconocidos', () => {
    const { fixture, form } = setup(true);
    load(true);
    fixture.detectChanges();
    for (const key of baseKeys) expect(form.personForm.controls[key].disabled).toBe(true);
    expect(form.personForm.controls.montoDemanda.value).toBe('');
    expect(form.personForm.controls.origenDatos.disabled).toBe(true);
    expect(fixture.nativeElement.textContent).toContain('Desconocido');
    expect(form.hasChanges()).toBe(false);
  });
  it('editar solo nombre conserva exactamente las cinco bases, monto null y procedencia', async () => {
    const { form } = setup(true);
    load(true);
    form.personForm.controls.nombre.setValue('Nombre corregido');
    // Even an injected value in a disabled control cannot alter the payload.
    form.personForm.controls.capital.setValue('999');
    form.personForm.controls.origenDatos.setValue('OTRO');
    await form.requestSave();
    const request = http.expectOne('/api/demandados/90');
    const { id, montoDemanda, saldoSistema, totalCobrar, gastosCobranza, ...original } = person;
    expect(request.request.body).toEqual({ ...original, nombre: 'Nombre corregido' });
    request.flush({ ...person, nombre: 'Nombre corregido', version: 8 });
    expect(form.record()?.person?.saldoSistema).toBeNull();
    expect(form.record()?.person?.montoDemanda).toBeNull();
    expect(form.record()?.person?.costasProcesales).toBe(33);
    expect(form.record()?.person?.gastosCobranza).toBe(gastosCobranza);
    expect(form.record()?.person?.totalCobrar).toBeNull();
    expect(form.record()?.person?.version).toBe(8);
  });
  for (const key of baseKeys) {
    it(
      'confirma la modificación de ' + key + ' y usa solo los derivados devueltos por backend',
      async () => {
        const { fixture, form } = setup(true);
        load(true);
        enable(form);
        form.personForm.controls[key].setValue('210.05');
        const pending = form.requestSave();
        fixture.detectChanges();
        http.expectNone((r) => r.method === 'PUT');
        expect(form.dialogMessage()).toContain('podrían diferir de los valores históricos');
        form.answer(true);
        await pending;
        const request = http.expectOne('/api/demandados/90');
        const body = request.request.body as DemandadoActualizacion;
        expect(body[key]).toBe(210.05);
        expect(body.version).toBe(7);
        for (const other of baseKeys.filter((k) => k !== key))
          expect(body[other]).toBe(person[other]);
        expect(body).not.toHaveProperty('saldoSistema');
        expect(body).not.toHaveProperty('gastosCobranza');
        expect(body.costasProcesales).toBe(
          key === 'costasProcesales' ? 210.05 : person.costasProcesales,
        );
        expect(body).not.toHaveProperty('totalCobrar');
        request.flush({
          ...person,
          [key]: 210.05,
          saldoSistema: 444.44,
          costasProcesales: 55.55,
          totalCobrar: 888.88,
          version: 8,
        });
        expect(form.record()?.person?.totalCobrar).toBe(888.88);
      },
    );
  }
  it('muestra la cobranza histórica de solo lectura y la conserva en la vista previa', () => {
    const { fixture, form } = setup(true);
    load(true);
    enable(form);
    form.personForm.controls.capital.setValue('200');
    fixture.detectChanges();
    const cobranza = fixture.nativeElement.querySelector('#edit-gastos-cobranza') as HTMLInputElement;
    expect(cobranza.readOnly).toBe(true);
    expect(cobranza.value).toBe(form.money(10));
    expect(form.montoPreview()).toBe('271.00');
  });
  for (const key of baseKeys) {
    for (const invalid of [null, undefined, '100', -1, 1.234, 10000000000]) {
      if (key === 'costasProcesales' && invalid === null) continue;
      it('bloquea PUT completo con base ' + key + '=' + String(invalid), async () => {
        const { form } = setup(true);
        load(true, { ...person, [key]: invalid } as unknown as DemandadoDto);
        form.personForm.controls.nombre.setValue('Otro nombre');
        expect(form.unsafeBases()).toBe(true);
        await form.requestSave();
        http.expectNone((r) => r.method === 'PUT');
        expect(() => personUpdate(form.personForm, form.record()!.person!, false)).toThrow(
          'desconocidas',
        );
      });
    }
  }
  it('conserva cero explícito y montoDemanda null; no normaliza desconocidos', async () => {
    const { form } = setup(true);
    load(true, { ...person, capital: 0 });
    form.personForm.controls.nombre.setValue('Editado');
    await form.requestSave();
    const r = http.expectOne('/api/demandados/90');
    expect(r.request.body.capital).toBe(0);
    expect(r.request.body).not.toHaveProperty('montoDemanda');
    r.flush({ ...person, capital: 0, version: 8 });
  });
  for (const invalid of ['', '-1', '1.234', '10000000000', '1e3', 'NaN']) {
    it('rechaza base introducida incompatible ' + invalid, async () => {
      const { form } = setup(true);
      load(true);
      enable(form);
      form.personForm.controls.capital.setValue(invalid);
      await form.requestSave();
      http.expectNone((r) => r.method === 'PUT');
      expect(form.error()).toBeTruthy();
    });
  }
  it('acepta límite de precisión sin redondear y rechaza monto con tres decimales', () => {
    const { form } = setup(true);
    load(true);
    enable(form);
    form.personForm.controls.capital.setValue('9999999999.99');
    expect(personUpdate(form.personForm, person, true).capital).toBe(9999999999.99);
    form.personForm.controls.montoDemanda.setValue('1.234');
    expect(() => personUpdate(form.personForm, person, true)).toThrow();
  });
  it('desactivar finanzas exige confirmar antes de restaurar las bases originales', async () => {
    const { form } = setup(true);
    load(true);
    enable(form);
    form.personForm.controls.capital.setValue('200');
    const pending = form.toggleFinancial({ target: { checked: false } } as unknown as Event);
    expect(form.personForm.controls.capital.value).toBe('200');
    form.answer(true);
    await pending;
    expect(form.personForm.controls.capital.value).toBe(String(person.capital));
    expect(form.personForm.controls.capital.disabled).toBe(true);
  });
  it('rechazar confirmación financiera conserva borrador y no escribe', async () => {
    const { form } = setup(true);
    load(true);
    enable(form);
    form.personForm.controls.capital.setValue('200');
    const pending = form.requestSave();
    form.answer(false);
    await pending;
    expect(form.personForm.controls.capital.value).toBe('200');
    http.expectNone((r) => r.method === 'PUT');
  });
  it('no usa confirmación financiera si los campos cambian mientras el diálogo está abierto', async () => {
    const { form } = setup(true);
    load(true);
    enable(form);
    form.personForm.controls.capital.setValue('200');
    const pending = form.requestSave();
    form.personForm.controls.capital.setValue('300');
    form.answer(true);
    await pending;
    http.expectNone((r) => r.method === 'PUT');
  });
  it('evita duplicados y bloquea salida mientras espera PUT', async () => {
    const { form } = setup(true);
    load(true);
    form.personForm.controls.nombre.setValue('Nuevo');
    await form.requestSave();
    await form.requestSave();
    expect(form.submitting()).toBe(true);
    expect(form.canLeave()).toBe(false);
    http.expectOne('/api/demandados/90').flush({ ...person, nombre: 'Nuevo', version: 8 });
    expect(form.submitting()).toBe(false);
  });
  for (const status of [400, 403, 404, 409]) {
    it('conserva formulario y versión ante HTTP ' + status, async () => {
      const { form } = setup(true);
      load(true);
      form.personForm.controls.nombre.setValue('Local');
      await form.requestSave();
      http
        .expectOne('/api/demandados/90')
        .flush({ error: 'DETALLE_INTERNO' }, { status, statusText: 'Error' });
      expect(form.personForm.controls.nombre.value).toBe('Local');
      expect(form.record()?.person?.version).toBe(7);
      if (status < 409) expect(form.error()).toContain('DETALLE_INTERNO');
      else expect(form.error()).toBeTruthy();
      expect(form.submitting()).toBe(false);
      http.expectNone((r) => r.method === 'PUT');
      if (status === 409) {
        expect(form.error()).toContain('versión o de integridad');
        expect(form.conflict()).toBe(true);
      }
    });
  }
  it('consulta tras 409 sin reemplazar y exige confirmación antes de cargar versión actual', async () => {
    const { form } = setup(true);
    load(true);
    form.personForm.controls.nombre.setValue('Local');
    await form.requestSave();
    http.expectOne('/api/demandados/90').flush({}, { status: 409, statusText: 'Conflict' });
    form.consultCurrent();
    http.expectOne('/api/demandados/90').flush({ ...person, nombre: 'Servidor', version: 9 });
    http.expectOne('/api/casos/80').flush(caso);
    expect(form.personForm.controls.nombre.value).toBe('Local');
    expect(form.record()?.person?.version).toBe(7);
    const rejected = form.useCurrent();
    form.answer(false);
    await rejected;
    expect(form.personForm.controls.nombre.value).toBe('Local');
    const accepted = form.useCurrent();
    form.answer(true);
    await accepted;
    expect(form.personForm.controls.nombre.value).toBe('Servidor');
    expect(form.record()?.person?.version).toBe(9);
    expect(form.hasChanges()).toBe(false);
    expect(form.conflict()).toBe(false);
    http.expectNone((r) => r.method === 'PUT');
  });
  it('no reintenta resultado incierto, permite consultarlo y mantiene el borrador', async () => {
    const { form } = setup(true);
    load(true);
    form.personForm.controls.nombre.setValue('Local');
    await form.requestSave();
    http.expectOne('/api/demandados/90').error(new ProgressEvent('error'));
    expect(form.uncertain()).toBe(true);
    expect(form.error()).toContain('posible');
    await form.requestSave();
    http.expectNone((r) => r.method === 'PUT');
    form.consultCurrent();
    http.expectOne('/api/demandados/90').flush({ ...person, nombre: 'Local', version: 8 });
    http.expectOne('/api/casos/80').flush(caso);
    expect(form.record()?.person?.version).toBe(7);
    expect(form.server()?.person?.version).toBe(8);
    expect(form.personForm.controls.nombre.value).toBe('Local');
  });
  it('no descarta borrador al fallar la consulta de recuperación', () => {
    const { form } = setup();
    load();
    form.caseForm.controls.juzgado.setValue('Local');
    form.consultCurrent();
    http.expectOne('/api/casos/80').flush({}, { status: 403, statusText: 'Forbidden' });
    expect(form.caseForm.controls.juzgado.value).toBe('Local');
    expect(form.checking()).toBe(false);
  });
  it('solicita confirmación para abandonar o recargar cambios', async () => {
    const { form } = setup();
    load();
    expect(form.canLeave()).toBe(true);
    form.caseForm.controls.juzgado.setValue('Local');
    const leave = form.canLeave();
    form.answer(false);
    expect(await leave).toBe(false);
    const event = { preventDefault: vi.fn(), returnValue: undefined };
    form.beforeUnload(event as unknown as BeforeUnloadEvent);
    expect(event.preventDefault).toHaveBeenCalled();
    const accepted = form.canLeave();
    form.answer(true);
    expect(await accepted).toBe(true);
  });
  for (const role of ['Admin', 'Asistente', 'Asesor legal']) {
    it('habilita ' + role + ' con alcance autorizado', () => {
      const { form } = setup(true, role, role === 'Admin' ? null : 1);
      load(true);
      expect(form.record()?.person?.id).toBe(90);
    });
  }
  for (const role of [
    'Gerente de sucursal',
    'Jefe de operaciones',
    'Gerencia general',
    'Auditoria',
    'Desconocido',
    'Asistente',
  ]) {
    it('deniega escritura a ' + role + ' sin alcance de edición', () => {
      const { form } = setup(true, role, null);
      expect(form.record()).toBeNull();
      http.expectNone(() => true);
    });
  }
  it('deniega expediente de otra sucursal antes de mostrar formularios', () => {
    const { form } = setup(true, 'Asistente', 2);
    load(true);
    expect(form.record()).toBeNull();
    expect(form.error()).toContain('sucursal');
  });
  it('comprueba pertenencia antes de consultar caso', () => {
    const { form } = setup(true);
    http.expectOne('/api/demandados/90').flush({ ...person, casoId: 81 });
    expect(form.record()).toBeNull();
    http.expectNone('/api/casos/80');
    expect(form.error()).toContain('pertenece');
  });
  it('cancela PUT y borra borrador al terminar sesión; respuestas anteriores no actualizan otro usuario', async () => {
    const { form, fixture, session } = setup(true);
    load(true);
    form.personForm.controls.nombre.setValue('Secreto');
    await form.requestSave();
    const pending = http.expectOne('/api/demandados/90');
    session.authenticated.set(false);
    expect(form.record()).toBeNull();
    expect(form.canLeave()).toBe(true);
    fixture.detectChanges();
    expect(pending.cancelled).toBe(true);
    expect(form.personForm.controls.nombre.value).not.toBe('Secreto');
    expect(form.server()).toBeNull();
  });
  it('cancela lecturas antiguas al cambiar de usuario', () => {
    const { form, fixture, session } = setup();
    const pending = http.expectOne('/api/casos/80');
    session.profile.set({ ...session.profile(), id: 999 });
    expect(form.record()).toBeNull();
    fixture.detectChanges();
    expect(pending.cancelled).toBe(true);
    http.expectOne('/api/casos/80').flush(caso);
    expect(form.record()?.caso.id).toBe(80);
  });
  it('rechaza IDs y versiones no válidas antes de editar', () => {
    const { form } = setup();
    http.expectOne('/api/casos/80').flush({ ...caso, version: null });
    expect(form.record()).toBeNull();
    expect(form.error()).toContain('versión');
  });
  it('no emite PUT sin cambios ni con formulario inválido', async () => {
    const { form } = setup();
    load();
    await form.requestSave();
    http.expectNone((r) => r.method === 'PUT');
    form.caseForm.controls.fechaTrasladoJuridico.setValue('2026-02-30');
    await form.requestSave();
    expect(form.error()).toBeTruthy();
    http.expectNone((r) => r.method === 'PUT');
  });
  it('sucursales, grupo y versión no pueden cambiar mediante controles manipulados', () => {
    const { form } = setup();
    load();
    form.caseForm.controls.sucursalId.setValue(10);
    const result = caseUpdate(form.caseForm, caso);
    expect(result.sucursalId).toBe(1);
    expect(result.grupoId).toBe(20);
    expect(result.version).toBe(4);
  });
});
