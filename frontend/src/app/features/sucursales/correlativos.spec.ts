import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { provideHttpClient, withInterceptors } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { Session } from '../../core/services/session';
import { TestSession } from '../../core/services/session.testing';
import { apiErrorInterceptor } from '../../core/http/api-error';
import { Correlativos } from './correlativos';
describe('Configuración administrativa de correlativos', () => {
  beforeEach(() =>
    TestBed.configureTestingModule({
      providers: [
        provideRouter([]),
        provideHttpClient(withInterceptors([apiErrorInterceptor])),
        provideHttpClientTesting(),
        { provide: Session, useExisting: TestSession },
      ],
    }),
  );
  afterEach(() => TestBed.inject(HttpTestingController).verify());
  function setup() {
    const fixture = TestBed.createComponent(Correlativos);
    fixture.detectChanges();
    const http = TestBed.inject(HttpTestingController);
    http.expectOne('/api/sucursales').flush([{ id: 1, codigo: '1', nombre: 'Sucursal' }]);
    fixture.componentInstance.select({ target: { value: '1' } } as unknown as Event);
    http.expectOne('/api/sucursales/1/correlativo').flush({ siguiente: 351, anterior: 351 });
    fixture.detectChanges();
    vi.spyOn(fixture.componentInstance.dialog(), 'open').mockImplementation(() => undefined);
    return { fixture, form: fixture.componentInstance, http };
  }
  it('consulta, confirma y guarda la configuración con su precondición', () => {
    const { form, http } = setup();
    form.next.set(800);
    form.confirm();
    expect(form.dialog().open).toHaveBeenCalledOnce();
    http.expectNone((request) => request.method === 'PUT');
    form.save();
    form.save();
    const request = http.expectOne('/api/sucursales/1/correlativo');
    expect(request.request.body).toEqual({ siguiente: 800, anterior: 351 });
    request.flush({ siguiente: 800, anterior: 800 });
    expect(form.success()).toContain('auditada');
  });
  it('cancelar no escribe y rechaza valores inválidos', () => {
    const { form, http } = setup();
    form.next.set(800);
    form.confirm();
    form.pendingCancel();
    form.save();
    for (const value of [0, -1, 1.5, 2147483648]) {
      form.next.set(value);
      form.confirm();
    }
    http.expectNone((request) => request.method === 'PUT');
    expect(form.error()).toContain('entero');
  });
  it('explica el número ocupado sin alterar el dato consultado', () => {
    const { form, http } = setup();
    form.next.set(800);
    form.confirm();
    form.save();
    http
      .expectOne('/api/sucursales/1/correlativo')
      .flush(
        { error: 'El correlativo ya está ocupado en la sucursal' },
        { status: 409, statusText: 'Conflict' },
      );
    expect(form.error()).toContain('ocupado');
    expect(form.current()?.siguiente).toBe(351);
    expect(form.next()).toBe(800);
  });
  it('impide solicitar un retroceso de la numeración', () => {
    const { form, http } = setup();
    form.next.set(350);
    form.confirm();
    expect(form.error()).toContain('solo puede avanzar');
    expect(form.dialog().open).not.toHaveBeenCalled();
    http.expectNone((request) => request.method === 'PUT');
  });
  for (const rol of [
    'Asistente',
    'Asesor legal',
    'Gerente de sucursal',
    'Gerencia general',
    'Auditoria',
    'Jefe de operaciones',
  ]) {
    it('no consulta ni configura para ' + rol, () => {
      const session = TestBed.inject(TestSession);
      session.profile.set({ ...session.profile(), rol, sucursalId: 1 });
      const fixture = TestBed.createComponent(Correlativos);
      fixture.detectChanges();
      fixture.componentInstance.confirm();
      fixture.componentInstance.save();
      TestBed.inject(HttpTestingController).expectNone(() => true);
    });
  }
});
