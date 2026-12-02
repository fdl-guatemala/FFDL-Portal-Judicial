import { TestBed } from '@angular/core/testing';
import { By } from '@angular/platform-browser';
import { provideHttpClient, withInterceptors } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { provideRouter } from '@angular/router';
import { vi } from 'vitest';
import { of } from 'rxjs';
import { DemandadoForm } from './demandado-form';
import { defendantForm, defendantPayload } from './registro-form';
import { Session } from '../../../core/services/session';
import { TestSession } from '../../../core/services/session.testing';
import {
  LEGACY_PREPARATION_ENABLED,
  LEGACY_PREVIEW_ENABLED,
} from '../../../core/services/legacy-preview-pilot';
import { apiErrorInterceptor } from '../../../core/http/api-error';
import { Registro } from './registro';
import { RegistroApi } from '../../../core/services/registro-api';
import { RegistroCatalogos } from '../../../core/services/registro-catalogos';
import { catalogueFixture, fillRegistration } from './registro.testing';

const endpoint = '/api/legacy/preparaciones/cartera/buscar';
const suggestion = () => ({
  procedenciaCartera: '00000000-0000-4000-8000-000000000001',
  codOpera: '0001',
  nombre: 'Persona sintética',
  expiresAt: new Date(Date.now() + 60000).toISOString(),
  capVencid: '1000.001',
  gaEnmora: '2.002',
  gaVencido: '3.003',
  intMorato: '4.004',
  importesSugeridos: {
    versionAsignacion: 'CARTERA-1',
    capital: '100',
    gastosAdministrativos: '20',
    mora: '5',
  },
});
describe('M4.4 · Consulta individual de cartera', () => {
  let http: HttpTestingController;
  beforeEach(() => {
    TestBed.configureTestingModule({
      providers: [
        provideRouter([]),
        provideHttpClient(withInterceptors([apiErrorInterceptor])),
        provideHttpClientTesting(),
        { provide: Session, useExisting: TestSession },
        { provide: LEGACY_PREVIEW_ENABLED, useValue: true },
        { provide: LEGACY_PREPARATION_ENABLED, useValue: true },
        { provide: RegistroCatalogos, useValue: { load: () => of(catalogueFixture) } },
      ],
    });
    http = TestBed.inject(HttpTestingController);
  });
  afterEach(() => {
    http.verify();
    vi.useRealTimers();
  });
  function setup(prefix = 'test-') {
    const fixture = TestBed.createComponent(DemandadoForm);
    const form = defendantForm();
    form.patchValue({ capital: '100', gastosAdministrativos: '20', mora: '5', edictos: '3' });
    fixture.componentRef.setInput('form', form);
    fixture.componentRef.setInput('prefix', prefix);
    fixture.componentRef.setInput('sucursalId', 1);
    fixture.detectChanges();
    const component = fixture.componentInstance;
    const dialog = vi.spyOn(component.replaceDialog()!, 'open').mockImplementation(() => undefined);
    component.codigo.setValue('0001');
    return { fixture, form, component, dialog };
  }
  it('autocompleta solo las bases proporcionadas por el backend y conserva edictos y costas editadas', () => {
    const { component, form } = setup();
    form.controls.capital.setValue('');
    form.controls.gastosAdministrativos.setValue('');
    form.controls.mora.setValue('');
    form.controls.costasProcesales.markAsDirty();
    form.controls.costasProcesales.setValue('125.50');
    component.buscar();
    http.expectOne(endpoint).flush({
      ...suggestion(),
      importesSugeridos: {
        versionAsignacion: 'CARTERA-1',
        capital: '6000.00',
        gastosAdministrativos: '300.00',
        mora: '50.00',
      },
    });
    expect(form.controls.capital.value).toBe('6000.00');
    expect(form.controls.gastosAdministrativos.value).toBe('300.00');
    expect(form.controls.mora.value).toBe('50.00');
    expect(form.controls.edictos.value).toBe('3');
    expect(form.controls.costasProcesales.value).toBe('125.50');
    expect(component.preview()).toBe('6828.50');
  });
  for (const replace of [true, false]) {
    it(`protege importes escritos incluso durante la consulta, decisión ${replace}`, () => {
      const { component, form, dialog } = setup();
      component.buscar();
      form.controls.capital.setValue('777.00');
      form.controls.capital.markAsDirty();
      http.expectOne(endpoint).flush(suggestion());
      expect(dialog).toHaveBeenCalledOnce();
      expect(form.controls.capital.value).toBe('777.00');
      component.aplicar(replace);
      expect(form.controls.capital.value).toBe(replace ? '100' : '777.00');
      expect(defendantPayload(form).procedenciaCartera).toBe(suggestion().procedenciaCartera);
    });
  }
  it('no redondea importes incompatibles y exige corregirlos antes de guardar', () => {
    const { component, form } = setup();
    form.controls.capital.setValue('');
    form.controls.gastosAdministrativos.setValue('');
    form.controls.mora.setValue('');
    component.buscar();
    http.expectOne(endpoint).flush({
      ...suggestion(),
      importesSugeridos: {
        versionAsignacion: 'CARTERA-1',
        capital: '10.001',
        gastosAdministrativos: '50.005',
        mora: '40.004',
      },
    });
    expect(form.controls.capital.value).toBe('10.001');
    expect(form.invalid).toBe(true);
    expect(() => defendantPayload(form)).toThrow();
    form.patchValue({ capital: '10.00', gastosAdministrativos: '50.01', mora: '40.00' });
    expect(defendantPayload(form)).toMatchObject({
      capital: 10,
      gastosAdministrativos: 50.01,
      mora: 40,
      procedenciaCartera: suggestion().procedenciaCartera,
    });
  });
  it('cancelar sustitución conserva un importe borrado manualmente y completa los vacíos sin editar', () => {
    const { component, form } = setup();
    form.controls.capital.setValue('');
    form.controls.capital.markAsDirty();
    form.controls.gastosAdministrativos.setValue('');
    form.controls.mora.setValue('');
    component.buscar();
    http.expectOne(endpoint).flush(suggestion());
    component.aplicar(false);
    expect(form.controls.capital.value).toBe('');
    expect(form.controls.gastosAdministrativos.value).toBe('20');
    expect(form.controls.mora.value).toBe('5');
    expect(form.invalid).toBe(true);
  });
  it('consulta por POST, mantiene ceros y transporta solo la procedencia y datos judiciales', () => {
    const { component, form } = setup();
    component.buscar();
    expect(component.searching()).toBe(true);
    expect(form.invalid).toBe(true);
    const req = http.expectOne(endpoint);
    expect(req.request.method).toBe('POST');
    expect(req.request.body).toEqual({ sucursalId: 1, codOpera: '0001' });
    req.flush(suggestion());
    expect(component.searching()).toBe(false);
    expect(form.controls.nombre.value).toBe('Persona sintética');
    expect(form.controls.referenciaOrigen.value).toBe('0001');
    form.controls.nombre.setValue('Nombre corregido');
    const payload = defendantPayload(form);
    expect(payload).toMatchObject({
      nombre: 'Nombre corregido',
      referenciaOrigen: '0001',
      capital: 100,
      gastosAdministrativos: 20,
      mora: 5,
      edictos: 3,
      procedenciaCartera: suggestion().procedenciaCartera,
    });
    for (const key of [
      'cartera',
      'carteraPendiente',
      'capVencid',
      'gaEnmora',
      'gaVencido',
      'intMorato',
    ])
      expect(payload).not.toHaveProperty(key);
    expect(form.controls.costasProcesales.value).toBe('500.00');
  });
  for (const replace of [true, false]) {
    it(`exige confirmación antes de sustituir un nombre escrito, decisión ${replace}`, () => {
      const { component, form, dialog } = setup();
      component.buscar();
      form.controls.nombre.setValue('Corrección durante la consulta');
      http.expectOne(endpoint).flush(suggestion());
      expect(dialog).toHaveBeenCalledOnce();
      expect(form.controls.nombre.value).toBe('Corrección durante la consulta');
      expect(form.controls.cartera.value).toBeNull();
      component.aplicar(replace);
      expect(form.controls.nombre.value).toBe(
        replace ? 'Persona sintética' : 'Corrección durante la consulta',
      );
      expect(defendantPayload(form).procedenciaCartera).toBe(suggestion().procedenciaCartera);
    });
  }
  it('cancela respuestas antiguas cuando cambia el código y permite otra consulta', () => {
    const { component, form } = setup();
    component.buscar();
    const old = http.expectOne(endpoint);
    component.codigo.setValue('0002');
    expect(old.cancelled).toBe(true);
    component.buscar();
    http.expectOne(endpoint).flush({ ...suggestion(), codOpera: '0002', nombre: 'Otra persona' });
    expect(form.controls.nombre.value).toBe('Otra persona');
    expect(form.controls.referenciaOrigen.value).toBe('0002');
    component.codigo.setValue('0003');
    expect(form.controls.cartera.value).toBeNull();
    expect(form.invalid).toBe(true);
    component.continuarManual();
    expect(defendantPayload(form).procedenciaCartera).toBeUndefined();
    expect(form.controls.nombre.value).toBe('Otra persona');
  });
  it('descarta confirmación pendiente y consulta al cambiar sucursal', () => {
    const { component, form, fixture } = setup();
    form.controls.nombre.setValue('Manual');
    component.buscar();
    http.expectOne(endpoint).flush(suggestion());
    fixture.componentRef.setInput('sucursalId', 2);
    fixture.detectChanges();
    component.aplicar(true);
    expect(form.controls.nombre.value).toBe('Manual');
    expect(form.controls.cartera.value).toBeNull();
    component.buscar();
    const req = http.expectOne(endpoint);
    expect(req.request.body.sucursalId).toBe(2);
    TestBed.inject(TestSession).contextChanges.next();
    expect(req.cancelled).toBe(true);
  });
  it('mantiene consultas y correcciones independientes para cada demandado', () => {
    const first = setup('uno-');
    const second = setup('dos-');
    first.component.buscar();
    http.expectOne(endpoint).flush(suggestion());
    expect(second.form.controls.nombre.value).toBe('');
    expect(second.form.controls.cartera.value).toBeNull();
    second.component.buscar();
    http.expectOne(endpoint).flush({ ...suggestion(), nombre: 'Segunda persona' });
    first.component.codigo.setValue('otro');
    expect(first.form.controls.cartera.value).toBeNull();
    expect(second.form.controls.cartera.value).not.toBeNull();
    expect(second.form.controls.nombre.value).toBe('Segunda persona');
  });
  for (const status of [400, 401, 403, 404, 409, 503]) {
    it(`conserva nombre e importes ante ${status}, sin alta manual silenciosa`, () => {
      const { component, form } = setup();
      form.controls.nombre.setValue('Nombre manual');
      component.buscar();
      http.expectOne(endpoint).flush({}, { status, statusText: 'Error' });
      expect(component.searching()).toBe(false);
      expect(form.controls.nombre.value).toBe('Nombre manual');
      expect(form.controls.capital.value).toBe('100');
      expect(form.controls.carteraPendiente.value).toBe(true);
      if (status === 404) expect(component.status()).toContain('duplicada');
      component.continuarManual();
      expect(defendantPayload(form).procedenciaCartera).toBeUndefined();
    });
  }
  it('invalida al vencer y conserva los datos para consultar o elegir alta manual', () => {
    vi.useFakeTimers();
    const { component, form, fixture } = setup();
    component.buscar();
    http
      .expectOne(endpoint)
      .flush({ ...suggestion(), expiresAt: new Date(Date.now() + 100).toISOString() });
    vi.advanceTimersByTime(101);
    expect(form.controls.cartera.value).toBeNull();
    expect(form.invalid).toBe(true);
    expect(component.status()).toContain('vencido');
    fixture.destroy();
  });
  it('rechaza respuestas ya expiradas y cancela peticiones al destruir el formulario', () => {
    const { component, form, fixture } = setup();
    component.buscar();
    http.expectOne(endpoint).flush({ ...suggestion(), expiresAt: '2000-01-01T00:00:00Z' });
    expect(form.controls.cartera.value).toBeNull();
    component.buscar();
    const req = http.expectOne(endpoint);
    fixture.destroy();
    expect(req.cancelled).toBe(true);
  });
  for (const role of [
    'Admin',
    'Asistente',
    'Asesor legal',
    'Gerente de sucursal',
    'Gerencia general',
    'Auditoria',
    'Jefe de operaciones',
  ]) {
    it(`respeta permiso efectivo de ${role}`, () => {
      const session = TestBed.inject(TestSession);
      session.profile.set({ id: 8, nombre: 'Sintético', rol: role, sucursalId: 1 });
      const { component, fixture } = setup();
      expect(component.canSearch()).toBe(['Admin', 'Asistente', 'Asesor legal'].includes(role));
      if (!component.canSearch()) {
        component.buscar();
        http.expectNone(endpoint);
      }
      fixture.componentRef.setInput('sucursalId', 2);
      fixture.detectChanges();
      expect(component.canSearch()).toBe(role === 'Admin');
      session.readOnly.set(true);
      expect(component.canSearch()).toBe(false);
    });
  }
  it('invalida una referencia editada sin borrar el nombre ni los importes', () => {
    const { component, form } = setup();
    component.buscar();
    http.expectOne(endpoint).flush(suggestion());
    form.controls.referenciaOrigen.setValue('otra');
    expect(form.controls.cartera.value).toBeNull();
    expect(form.controls.carteraPendiente.value).toBe(true);
    expect(form.controls.nombre.value).toBe('Persona sintética');
    expect(form.controls.capital.value).toBe('100');
  });
  it('confirma también antes de rellenar un nombre borrado durante la petición', () => {
    const { component, form, dialog } = setup();
    component.buscar();
    form.controls.nombre.markAsDirty();
    form.controls.nombre.setValue('');
    http.expectOne(endpoint).flush(suggestion());
    expect(dialog).toHaveBeenCalledOnce();
    expect(form.controls.nombre.value).toBe('');
    component.aplicar(true);
    expect(form.controls.nombre.value).toBe('Persona sintética');
  });
  it('invalida la sucursal inmediatamente, antes de otra revisión o respuesta de Angular', () => {
    vi.spyOn(TestBed.inject(RegistroApi), 'siguienteCorrelativo').mockReturnValue(
      of({ siguiente: 1 }),
    );
    const fixture = TestBed.createComponent(Registro);
    fixture.detectChanges();
    const registration = fixture.componentInstance;
    fillRegistration(registration);
    fixture.detectChanges();
    const child = fixture.debugElement.query(By.directive(DemandadoForm))
      .componentInstance as DemandadoForm;
    vi.spyOn(child.replaceDialog()!, 'open').mockImplementation(() => undefined);
    child.codigo.setValue('0001');
    child.buscar();
    http.expectOne(endpoint).flush(suggestion());
    child.aplicar(false);
    registration.requestReview();
    expect(registration.review()).not.toBeNull();
    registration.caso.controls.sucursalId.setValue(2);
    expect(registration.demandados.at(0).controls.cartera.value).toBeNull();
    registration.save();
    expect(registration.review()).toBeNull();
    http.expectNone('/api/casos/registro-completo');
  });
  it('comprueba expiración al confirmar aunque el temporizador no haya ejecutado', () => {
    vi.spyOn(TestBed.inject(RegistroApi), 'siguienteCorrelativo').mockReturnValue(
      of({ siguiente: 1 }),
    );
    const fixture = TestBed.createComponent(Registro);
    fixture.detectChanges();
    const registration = fixture.componentInstance;
    fillRegistration(registration);
    const form = registration.demandados.at(0);
    const expiresAt = new Date(Date.now() + 60000).toISOString();
    form.controls.cartera.setValue({
      token: suggestion().procedenciaCartera,
      codOpera: '0001',
      sucursalId: 1,
      expiresAt,
    });
    registration.requestReview();
    expect(registration.review()).not.toBeNull();
    const clock = vi.spyOn(Date, 'now').mockReturnValue(Date.parse(expiresAt) + 1);
    registration.save();
    clock.mockRestore();
    expect(registration.review()).toBeNull();
    expect(form.controls.carteraPendiente.value).toBe(true);
    http.expectNone('/api/casos/registro-completo');
  });
  it('no muestra ni consulta el buscador con las funciones deshabilitadas', () => {
    TestBed.resetTestingModule();
    TestBed.configureTestingModule({
      providers: [{ provide: LEGACY_PREPARATION_ENABLED, useValue: false }],
    });
    const fixture = TestBed.createComponent(DemandadoForm);
    fixture.componentRef.setInput('form', defendantForm());
    fixture.componentRef.setInput('prefix', 'off-');
    fixture.detectChanges();
    expect(fixture.nativeElement.textContent).not.toContain('Buscar asistencia');
    fixture.componentInstance.buscar();
    http.expectNone(endpoint);
  });
  it('envía la referencia en el registro completo e invalida ante publicación sustituida', () => {
    vi.spyOn(TestBed.inject(RegistroApi), 'siguienteCorrelativo').mockReturnValue(
      of({ siguiente: 1 }),
    );
    const fixture = TestBed.createComponent(Registro);
    fixture.detectChanges();
    const registration = fixture.componentInstance;
    fillRegistration(registration);
    fixture.detectChanges();
    const form = registration.demandados.at(0);
    const child = fixture.debugElement.query(By.directive(DemandadoForm))
      .componentInstance as DemandadoForm;
    vi.spyOn(child.replaceDialog()!, 'open').mockImplementation(() => undefined);
    child.codigo.setValue('0001');
    child.buscar();
    http.expectOne(endpoint).flush(suggestion());
    child.aplicar(false);
    registration.requestReview();
    registration.save();
    const req = http.expectOne('/api/casos/registro-completo');
    expect(req.request.body.demandados[0].procedenciaCartera).toBe(suggestion().procedenciaCartera);
    req.flush(
      { message: 'La procedencia ya no es válida; realice una nueva consulta de cartera' },
      { status: 409, statusText: 'Conflict' },
    );
    expect(form.controls.cartera.value).toBeNull();
    expect(form.controls.nombre.value).toBe('Persona real');
    registration.requestReview();
    expect(registration.review()).toBeNull();
    expect(registration.uncertain()).toBe(false);
  });
});
