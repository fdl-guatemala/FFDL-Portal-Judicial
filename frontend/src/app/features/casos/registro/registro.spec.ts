import { TestBed } from '@angular/core/testing';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { provideHttpClient, withInterceptors } from '@angular/common/http';
import { provideRouter } from '@angular/router';
import { of, throwError } from 'rxjs';
import { vi } from 'vitest';
import { Registro } from './registro';
import { Session } from '../../../core/services/session';
import { TestSession } from '../../../core/services/session.testing';
import { RegistroCatalogos } from '../../../core/services/registro-catalogos';
import { RegistroApi } from '../../../core/services/registro-api';
import { apiErrorInterceptor } from '../../../core/http/api-error';
import { catalogueFixture, fillRegistration, registrationFixture } from './registro.testing';
import { centavos, importeDesdeCentavos, money } from '../../../core/models/importe';
import { defendantForm, defendantPayload } from './registro-form';
import { FormControl } from '@angular/forms';

describe('Registro completo de expedientes', () => {
  let http: HttpTestingController;
  let useRealPreview: () => void;
  const loader = { load: vi.fn(() => of(catalogueFixture)) };
  beforeEach(() => {
    loader.load.mockReset().mockReturnValue(of(catalogueFixture));
    TestBed.configureTestingModule({
      providers: [
        provideRouter([]),
        { provide: Session, useExisting: TestSession },
        { provide: RegistroCatalogos, useValue: loader },
        provideHttpClient(withInterceptors([apiErrorInterceptor])),
        provideHttpClientTesting(),
      ],
    });
    http = TestBed.inject(HttpTestingController);
    const preview = vi.spyOn(TestBed.inject(RegistroApi), 'siguienteCorrelativo')
      .mockReturnValue(of({ siguiente: 351 }));
    useRealPreview = () => preview.mockRestore();
  });
  afterEach(() => http.verify());
  function setup() {
    const fixture = TestBed.createComponent(Registro);
    fixture.detectChanges();
    vi.spyOn(fixture.componentInstance.discardDialog(), 'open').mockImplementation(() => undefined);
    return { fixture, form: fixture.componentInstance };
  }
  it('envía fecha de traslado null al registrar sin ella y conserva presentación', () => {
    const { form } = setup();
    fillRegistration(form);
    form.caso.controls.fechaTrasladoJuridico.setValue('');
    form.caso.controls.fechaPresentacionDemanda.setValue('2026-11-10');
    form.requestReview();
    expect(form.review()?.caso.fechaTrasladoJuridico).toBeNull();
    form.save();
    const request = http.expectOne('/api/casos/registro-completo');
    expect(request.request.body.caso.fechaTrasladoJuridico).toBeNull();
    expect(request.request.body.caso.fechaPresentacionDemanda).toBe('2026-11-10');
    request.flush({ ...registrationFixture, caso: { ...registrationFixture.caso, fechaTrasladoJuridico: null } });
  });
  it('registra un individual en una sola solicitud sin IDs, versiones ni derivados', () => {
    const { form, fixture } = setup();
    fillRegistration(form);
    form.requestReview();
    expect(form.review()).toBeTruthy();
    http.expectNone('/api/casos/registro-completo');
    form.save();
    form.save();
    const request = http.expectOne('/api/casos/registro-completo');
    expect(request.request.method).toBe('POST');
    expect(request.request.body.grupo).toBeNull();
    expect(request.request.body.demandados).toHaveLength(1);
    expect(request.request.body.demandados[0]).toEqual({
      nombre: 'Persona real',
      costasProcesales: null,
      capital: 100,
      gastosAdministrativos: 20,
      mora: 5,
      edictos: 3,
      origenDatos: null,
      referenciaOrigen: null,
    });
    for (const key of ['id', 'version', 'grupoId', 'actualizadoEn'])
      expect(request.request.body.caso).not.toHaveProperty(key);
    for (const key of ['id', 'casoId', 'version', 'montoDemanda', 'saldoSistema', 'totalCobrar'])
      expect(request.request.body.demandados[0]).not.toHaveProperty(key);
    expect(form.submitting()).toBe(true);
    request.flush(registrationFixture);
    fixture.detectChanges();
    expect(form.result()).toEqual(registrationFixture);
    expect(
      (fixture.nativeElement as HTMLElement).querySelector('a[href="/casos/registrados/80"]'),
    ).toBeTruthy();
    expect((fixture.nativeElement as HTMLElement).textContent).toContain('978.00');
    form.save();
    http.expectNone('/api/casos/registro-completo');
  });
  it('registra un grupo nuevo con importes individuales distintos', () => {
    const { form, fixture } = setup();
    fillRegistration(form);
    form.setGroup(true);
    form.grupo.patchValue({ codigo: 'GR-1', nombre: 'Grupo nuevo' });
    form.addDefendant();
    form.demandados.at(1).patchValue({
      nombre: 'Otra persona',
      capital: '4800.05',
      gastosAdministrativos: '100',
      mora: '100',
      edictos: '0',
      montoDemanda: '999.99',
    });
    fixture.detectChanges();
    const cobranza = Array.from(
      (fixture.nativeElement as HTMLElement).querySelectorAll<HTMLInputElement>('input[id$="-gastos-cobranza"]'),
    );
    expect(cobranza.map(({ value, readOnly }) => [value, readOnly])).toEqual([
      ['Q350.00', true],
      ['Q350.00', true],
    ]);
    form.requestReview();
    form.save();
    const request = http.expectOne('/api/casos/registro-completo');
    expect(request.request.body.grupo).toEqual({ codigo: 'GR-1', nombre: 'Grupo nuevo' });
    expect(request.request.body.demandados[1].capital).toBe(4800.05);
    expect(request.request.body.demandados[0].capital).toBe(100);
    expect((fixture.nativeElement as HTMLElement)
      .querySelector<HTMLInputElement>('#demandado-1-monto-calculado')?.value).toBe('5850.06');
    expect(request.request.body.demandados[1].costasProcesales).toBeNull();
    expect(request.request.body.demandados[1]).not.toHaveProperty('montoDemanda');
    expect(request.request.body.demandados[1]).not.toHaveProperty('gastosCobranza');
    const response = structuredClone(registrationFixture);
    response.grupo = { id: 20, codigo: 'GR-1', nombre: 'Grupo nuevo', version: 0, casoId: null };
    response.caso.grupoId = 20;
    response.demandados.push({
      ...response.demandados[0],
      id: 91,
      nombre: 'Otra persona',
      capital: 4800.05,
      gastosAdministrativos: 100,
      mora: 100,
      saldoSistema: 5000.05,
      costasProcesales: 500.01,
      edictos: 0,
      montoDemanda: 5850.06,
      totalCobrar: 5850.06,
    });
    request.flush(response);
    expect(form.result()?.demandados.map((person) => person.gastosCobranza)).toEqual([350, 350]);
  });
  it('requiere las cuatro bases de captura y admite cero sin exigir montoDemanda', () => {
    const { form, fixture } = setup();
    fillRegistration(form);
    for (const key of [
      'capital',
      'gastosAdministrativos',
      'mora',
      'edictos',
    ] as const) {
      form.demandados.at(0).controls[key].setValue('');
      form.requestReview();
      expect(form.review()).toBeNull();
      form.demandados.at(0).controls[key].setValue('0');
    }
    form.requestReview();
    fixture.detectChanges();
    expect((fixture.nativeElement as HTMLElement)
      .querySelector<HTMLInputElement>('#demandado-0-monto-calculado')?.value).toBe('850.00');
    expect(form.review()?.demandados[0]).not.toHaveProperty('montoDemanda');
    expect(form.review()?.demandados[0].capital).toBe(0);
  });
  it('valida referencias, fecha y nombre', () => {
    const { form } = setup();
    form.requestReview();
    expect(form.form.invalid).toBe(true);
    fillRegistration(form);
    form.caso.controls.estadoId.setValue(999);
    form.requestReview();
    expect(form.review()).toBeNull();
    form.caso.controls.estadoId.setValue(null);
    form.caso.controls.fechaTrasladoJuridico.setValue('2026-02-30');
    form.requestReview();
    expect(form.review()).toBeNull();
    form.caso.controls.fechaTrasladoJuridico.setValue('2026-11-04');
    form.demandados.at(0).controls.nombre.setValue('   ');
    form.requestReview();
    expect(form.review()).toBeNull();
    http.expectNone('/api/casos/registro-completo');
  });
  it('descarta la previsión de otra sucursal y presenta el correlativo confirmado por el servidor', () => {
    useRealPreview();
    const { form, fixture } = setup();
    fillRegistration(form);
    fixture.detectChanges();
    const first = http.expectOne('/api/sucursales/1/correlativo/siguiente');
    const field = fixture.nativeElement.querySelector('#field-registro-correlativo') as HTMLInputElement;
    expect(field.readOnly).toBe(true);
    form.caso.controls.sucursalId.setValue(2);
    fixture.detectChanges();
    expect(first.cancelled).toBe(true);
    expect(field.value).toBe('');
    http.expectOne('/api/sucursales/2/correlativo/siguiente').flush({ siguiente: 780 });
    fixture.detectChanges();
    expect(field.value).toBe('780');
    form.caso.controls.correlativo.setValue(990001);
    form.requestReview();
    expect(form.review()?.caso.correlativo).toBeUndefined();
    form.save();
    const post = http.expectOne('/api/casos/registro-completo');
    expect(post.request.body.caso.correlativo).toBeUndefined();
    post.flush({ ...registrationFixture, caso: { ...registrationFixture.caso, sucursalId: 2, correlativo: 781 } });
    fixture.detectChanges();
    expect(fixture.nativeElement.textContent).toContain('Expediente registrado con correlativo 781.');
  });
  it('consulta la sucursal efectiva del operativo y permite reintentar tras un error', () => {
    useRealPreview();
    TestBed.inject(TestSession).select(2);
    const { form, fixture } = setup();
    const id = TestBed.inject(TestSession).profile().sucursalId;
    const path = '/api/sucursales/' + id + '/correlativo/siguiente';
    http.expectOne(path).flush({}, { status: 500, statusText: 'Error' });
    fixture.detectChanges();
    expect(fixture.nativeElement.textContent).toContain('No se pudo consultar el correlativo previsto.');
    form.reintentarCorrelativo();
    fixture.detectChanges();
    http.expectOne(path).flush({ siguiente: 501 });
    fixture.detectChanges();
    expect(form.correlativoPrevisto().numero).toBe(501);
  });
  it('rechaza código y nombre de grupo vacíos o fuera de longitud', () => {
    const { form } = setup();
    fillRegistration(form);
    form.setGroup(true);
    form.requestReview();
    expect(form.review()).toBeNull();
    form.grupo.patchValue({ codigo: 'X'.repeat(31), nombre: 'Nombre' });
    form.requestReview();
    expect(form.review()).toBeNull();
    form.grupo.patchValue({ codigo: 'X', nombre: ' ' });
    form.requestReview();
    expect(form.review()).not.toBeNull();
  });
  it('confirma antes de quitar demandados y conserva los datos al cancelar', () => {
    const { form } = setup();
    form.setGroup(true);
    form.addDefendant();
    form.demandados.at(1).controls.nombre.setValue('Conservar');
    form.removeDefendant(1);
    expect(form.demandados.length).toBe(2);
    expect(form.discardDialog().open).toHaveBeenCalled();
    form.cancelDiscard();
    form.acceptDiscard();
    expect(form.demandados.length).toBe(2);
    form.removeDefendant(1);
    form.acceptDiscard();
    expect(form.demandados.length).toBe(1);
    form.removeDefendant(0);
    expect(form.demandados.length).toBe(1);
  });
  it('desactiva grupo únicamente tras confirmar, conserva primero y limpia grupo', () => {
    const { form } = setup();
    fillRegistration(form);
    form.setGroup(true);
    form.grupo.patchValue({ codigo: 'G', nombre: 'Nombre' });
    form.addDefendant();
    const first = form.demandados.at(0).getRawValue();
    form.setGroup(false);
    form.cancelDiscard();
    expect(form.groupMode()).toBe(true);
    expect(form.demandados.length).toBe(2);
    form.setGroup(false);
    form.acceptDiscard();
    expect(form.groupMode()).toBe(false);
    expect(form.demandados.length).toBe(1);
    expect(form.demandados.at(0).getRawValue()).toEqual(first);
    expect(form.grupo.getRawValue()).toEqual({ codigo: '', nombre: '' });
    form.requestReview();
    expect(form.review()?.grupo).toBeNull();
  });
  it('no permite agregar demandados fuera de modo grupal ni eliminar el único', () => {
    const { form } = setup();
    form.addDefendant();
    form.removeDefendant(0);
    expect(form.demandados.length).toBe(1);
  });
  for (const role of [2, 3]) {
    it(`bloquea la sucursal al operativo de fixture ${role} y no confía en el control manipulado`, () => {
      const session = TestBed.inject(TestSession);
      session.select(role);
      const { form } = setup();
      form.setGroup(true);
      expect(form.groupMode()).toBe(true);
      form.setGroup(false);
      fillRegistration(form);
      form.caso.controls.sucursalId.setValue(999);
      expect(form.caso.controls.sucursalId.disabled).toBe(true);
      form.requestReview();
      expect(form.review()?.caso.sucursalId).toBe(session.profile().sucursalId);
    });
  }
  for (const role of [4, 5, 6, 7]) {
    it(`no registra con rol de lectura de fixture ${role}`, () => {
      TestBed.inject(TestSession).select(role);
      const { form } = setup();
      fillRegistration(form);
      form.requestReview();
      form.save();
      expect(form.allowed()).toBe(false);
      http.expectNone('/api/casos/registro-completo');
    });
  }
  it('deniega registro al operativo sin sucursal', () => {
    TestBed.inject(TestSession).profile.set({
      id: 7,
      rol: 'Asistente',
      nombre: 'Sin sucursal',
      sucursalId: null,
    });
    const { form } = setup();
    fillRegistration(form);
    form.requestReview();
    expect(form.review()).toBeNull();
    expect(loader.load).not.toHaveBeenCalled();
  });
  for (const status of [400, 403, 409]) {
    it(`conserva todos los datos ante HTTP ${status} y no reintenta`, () => {
      const { form } = setup();
      fillRegistration(form);
      form.setGroup(true);
      form.grupo.patchValue({ codigo: 'G', nombre: 'Nombre' });
      const before = form.form.getRawValue();
      form.requestReview();
      form.save();
      http.expectOne('/api/casos/registro-completo').flush({}, { status, statusText: 'Error' });
      expect(form.form.getRawValue()).toEqual(before);
      expect(form.review()).toBeNull();
      expect(form.submitting()).toBe(false);
      expect(form.error()).toBeTruthy();
      expect(form.result()).toBeNull();
      expect(form.uncertain()).toBe(false);
      form.requestReview();
      expect(form.review()).not.toBeNull();
      http.expectNone('/api/casos/registro-completo');
    });
  }
  for (const status of [0, 500, 502, 503, 504]) {
    it(`bloquea el reenvío ante resultado incierto ${status} hasta verificación explícita`, () => {
      const { form, fixture } = setup();
      fillRegistration(form);
      const before = form.form.getRawValue();
      form.requestReview();
      form.save();
      const request = http.expectOne('/api/casos/registro-completo');
      if (status === 0) request.error(new ProgressEvent('error'));
      else request.flush({}, { status, statusText: 'Error de servidor' });
      expect(form.uncertain()).toBe(true);
      expect(form.error()).toContain('podría haberse creado');
      expect(form.error()).toContain('sucursal 1');
      expect(form.form.getRawValue()).toEqual(before);
      expect(form.submitting()).toBe(false);
      expect(form.result()).toBeNull();
      form.requestReview();
      form.save();
      expect(form.review()).toBeNull();
      http.expectNone('/api/casos/registro-completo');

      fixture.detectChanges();
      const element = fixture.nativeElement as HTMLElement;
      const verificar = Array.from(element.querySelectorAll('button'))
        .find((button) => button.textContent.includes('Ya verifiqué'));
      expect(verificar).toBeDefined();
      verificar?.click();
      expect(form.uncertain()).toBe(false);
      form.save();
      http.expectNone('/api/casos/registro-completo');
      form.requestReview();
      expect(form.review()).not.toBeNull();
    });
  }
  it('bloquea el reenvío si la respuesta de alta llega sin el expediente', () => {
    const { form } = setup();
    fillRegistration(form);
    form.requestReview();
    form.save();
    http.expectOne('/api/casos/registro-completo').flush(null, { status: 201, statusText: 'Created' });
    expect(form.result()).toBeNull();
    expect(form.uncertain()).toBe(true);
    form.requestReview();
    form.save();
    http.expectNone('/api/casos/registro-completo');
  });
  it('exige volver a revisar si cambian los datos después de la revisión', () => {
    const { form } = setup();
    fillRegistration(form);
    form.requestReview();
    form.caso.controls.juzgado.setValue('Cambio');
    form.save();
    http.expectNone('/api/casos/registro-completo');
    expect(form.review()).toBeNull();
    expect(form.error()).toContain('cambiaron');
  });
  it('conserva datos y bloquea guardado si falla la carga de catálogos', () => {
    loader.load.mockReturnValue(throwError(() => new Error('Sin conexión')));
    const { form } = setup();
    fillRegistration(form);
    form.requestReview();
    expect(form.review()).toBeNull();
    expect(form.catalogError()).toBeTruthy();
    loader.load.mockReturnValue(of(catalogueFixture));
    form.loadCatalogues();
    expect(form.caso.controls.correlativo.value).toBe(10);
    form.requestReview();
    expect(form.review()).not.toBeNull();
  });
  it('utiliza identificadores HTML únicos al repetir demandados', () => {
    const { form, fixture } = setup();
    form.setGroup(true);
    form.addDefendant();
    fixture.detectChanges();
    const ids = [...(fixture.nativeElement as HTMLElement).querySelectorAll('[id]')].map(
      (node) => node.id,
    );
    expect(new Set(ids).size).toBe(ids.length);
  });
});

describe('Importes de captura', () => {
  for (const value of ['-1', '1.001', '10000000000.00', '1e3', '1,00', 'abc', 'NaN', 'Infinity']) {
    it(`rechaza ${value}`, () => expect(money()(new FormControl(value))).toEqual({ money: true }));
  }
  for (const value of ['0', '0.00', '10.05', '9999999999.99']) {
    it(`admite ${value} sin cálculo monetario`, () =>
      expect(money()(new FormControl(value))).toBeNull());
  }
  it('no serializa un formulario con bases vacías', () =>
    expect(() => defendantPayload(defendantForm())).toThrow());
  it('distingue cero de desconocido y conserva importes con signo donde están permitidos', () => {
    expect(centavos('0.00')).toBe(0n);
    expect(centavos('9999999999.99')).toBe(999999999999n);
    expect(centavos(null)).toBeNull();
    expect(centavos('')).toBeNull();
    expect(money(true)(new FormControl('-0.01'))).toBeNull();
    expect(importeDesdeCentavos(-1n)).toBe('-0.01');
  });
});
