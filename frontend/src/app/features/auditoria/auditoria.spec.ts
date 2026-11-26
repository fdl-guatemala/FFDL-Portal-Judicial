import { provideHttpClient, withInterceptors } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { RouterTestingHarness } from '@angular/router/testing';
import { apiErrorInterceptor } from '../../core/http/api-error';
import { Session } from '../../core/services/session';
import { TestSession } from '../../core/services/session.testing';
import { AuditDetail } from './audit-detail';
import { AuditList } from './audit-list';
import { routes } from './auditoria.routes';

const auditFixture = {
  id: 8,
  usuarioId: 1,
  accion: 'EDITAR',
  tabla: 'casos',
  registroId: 4,
  valorAnterior: { estadoId: 1 },
  valorNuevo: { estadoId: 2 },
  fecha: '2026-11-05T10:00:00',
};

describe('Módulo real de auditoría', () => {
  let http: HttpTestingController;

  beforeEach(() => {
    TestBed.configureTestingModule({
      providers: [
        provideRouter([{ path: 'auditoria', children: routes }]),
        provideHttpClient(withInterceptors([apiErrorInterceptor])),
        provideHttpClientTesting(),
        { provide: Session, useExisting: TestSession },
      ],
    });
    http = TestBed.inject(HttpTestingController);
    TestBed.inject(TestSession).select(1);
  });

  afterEach(() => http.verify());

  it('carga el listado real y filtra texto en los campos del DTO', async () => {
    const harness = await RouterTestingHarness.create();
    const list = await harness.navigateByUrl('/auditoria', AuditList);
    http.expectOne('/api/auditoria').flush([
      auditFixture,
      { ...auditFixture, id: 9, usuarioId: 7, accion: 'CREAR', registroId: 6 },
    ]);
    harness.detectChanges();
    expect(harness.routeNativeElement?.querySelector('table')).toBeTruthy();
    expect(harness.routeNativeElement?.textContent).toContain('Auditoría del sistema');
    expect(harness.routeNativeElement?.textContent).toContain('05/11/2026 10:00');
    expect(harness.routeNativeElement?.querySelector('button.secondary')?.textContent?.trim()).toBe('Ver detalle');
    expect(harness.routeNativeElement?.querySelector('a.detail-link')).toBeNull();
    expect(harness.routeNativeElement?.querySelector('.badge.update')?.textContent?.trim()).toBe('EDITAR');
    expect(harness.routeNativeElement?.querySelector('.badge.create')?.textContent?.trim()).toBe('CREAR');
    list.query.set('7');
    harness.detectChanges();
    expect(list.filtered().map((entry) => entry.id)).toEqual([9]);
  });

  it('envía los filtros soportados por AuditoriaController', async () => {
    const harness = await RouterTestingHarness.create();
    const list = await harness.navigateByUrl('/auditoria', AuditList);
    http.expectOne('/api/auditoria').flush([]);
    list.tableFilter.set('casos');
    list.recordFilter.set('4');
    list.applyFilters();
    http.expectOne('/api/auditoria?tabla=casos&registroId=4').flush([auditFixture]);
    harness.detectChanges();
    expect(list.filtered()).toHaveLength(1);
  });

  it('muestra el mensaje de error del backend sin romper el listado', async () => {
    const harness = await RouterTestingHarness.create();
    await harness.navigateByUrl('/auditoria', AuditList);
    http
      .expectOne('/api/auditoria')
      .flush({ message: 'La consulta de auditoría requiere permisos de administración' }, {
        status: 403,
        statusText: 'Forbidden',
      });
    harness.detectChanges();
    expect(harness.routeNativeElement?.textContent).toContain(
      'La consulta de auditoría requiere permisos de administración',
    );
    expect(harness.routeNativeElement?.querySelector('table')).toBeNull();
  });

  it('abre el registro seleccionado al pulsar Ver detalle', async () => {
    const harness = await RouterTestingHarness.create();
    await harness.navigateByUrl('/auditoria', AuditList);
    http.expectOne('/api/auditoria').flush([auditFixture]);
    harness.detectChanges();
    const button = harness.routeNativeElement?.querySelector<HTMLButtonElement>('tbody button.secondary');
    expect(button?.textContent?.trim()).toBe('Ver detalle');
    button!.click();
    await harness.fixture.whenStable();
    http.expectOne('/api/auditoria/8').flush(auditFixture);
    harness.detectChanges();
    expect(harness.routeNativeElement?.textContent).toContain('Detalle de auditoría');
  });

  it('carga el detalle real y conserva los valores de auditoría', async () => {
    const harness = await RouterTestingHarness.create();
    const detail = await harness.navigateByUrl('/auditoria/8', AuditDetail);
    http.expectOne('/api/auditoria/8').flush(auditFixture);
    harness.detectChanges();
    expect(harness.routeNativeElement?.textContent).toContain('Detalle de auditoría');
    expect(harness.routeNativeElement?.textContent).toContain('EDITAR');
    expect(harness.routeNativeElement?.textContent).toContain('05/11/2026 10:00');
    detail.showOriginal.set(true);
    harness.detectChanges();
    expect(harness.routeNativeElement?.textContent).toContain('"estadoId": 2');
  });

  it('presenta cambios accesibles, filtra iguales y muestra originales sin nuevas solicitudes HTTP', async () => {
    const harness = await RouterTestingHarness.create();
    const detail = await harness.navigateByUrl('/auditoria/8', AuditDetail);
    const original = { ...auditFixture, accion: 'MODIFICAR',
      valorAnterior: { nombre: '<img src=x onerror=alert(1)>', capital: '5000.0001', activo: false },
      valorNuevo: { nombre: '<script>alert(1)</script>', capital: '4500.0001', activo: false } };
    http.expectOne(request => request.method === 'GET' && request.url === '/api/auditoria/8').flush(original);
    harness.detectChanges();
    const root = harness.routeNativeElement!;
    expect(root.querySelector('section[aria-labelledby="changes-title"] h2')?.textContent).toBe('Cambios registrados');
    expect(root.querySelectorAll('.change')).toHaveLength(2);
    expect(root.querySelectorAll('.new-value')).toHaveLength(2);
    expect(root.querySelector('article')?.getAttribute('aria-label')).toContain('Modificado');
    expect(root.querySelector('script, img')).toBeNull();
    const checkbox = root.querySelector<HTMLInputElement>('input[type="checkbox"]')!;
    expect(checkbox.checked).toBe(true);
    checkbox.checked = false; checkbox.dispatchEvent(new Event('change')); harness.detectChanges();
    expect(root.querySelectorAll('.change')).toHaveLength(3);
    expect(root.querySelectorAll('.new-value')).toHaveLength(2);
    const disclosure = root.querySelector<HTMLDetailsElement>('details')!;
    expect(disclosure.querySelector('summary')?.textContent).toBe('Mostrar información completa');
    expect(root.querySelector('pre')).toBeNull();
    disclosure.open = true; disclosure.dispatchEvent(new Event('toggle')); harness.detectChanges();
    expect(root.querySelectorAll('pre')).toHaveLength(2);
    expect(root.querySelectorAll('pre')[0].textContent).toBe(JSON.stringify(original.valorAnterior, null, 2));
    expect(root.querySelectorAll('pre')[1].textContent).toBe(JSON.stringify(original.valorNuevo, null, 2));
    expect(detail.entry()?.valorNuevo).toEqual(original.valorNuevo);
    http.expectNone(request => request.method !== 'GET');
    http.expectNone(() => true);
  });

  it('presenta la eliminación sin valores nuevos verdes y conserva el original disponible', async () => {
    const harness = await RouterTestingHarness.create();
    await harness.navigateByUrl('/auditoria/8', AuditDetail);
    http.expectOne('/api/auditoria/8').flush({ ...auditFixture, accion: 'ELIMINAR', valorNuevo: null });
    harness.detectChanges();
    expect(harness.routeNativeElement?.querySelector('.removed-value')).toBeTruthy();
    expect(harness.routeNativeElement?.querySelector('.new-value')).toBeNull();
    expect(harness.routeNativeElement?.textContent).toContain('Retirado');
  });

  it('mantiene disponibles los originales cuando los datos recibidos no se pueden comparar', async () => {
    const harness = await RouterTestingHarness.create();
    const detail = await harness.navigateByUrl('/auditoria/8', AuditDetail);
    http.expectOne('/api/auditoria/8').flush({ ...auditFixture, valorAnterior: '{incompleto' });
    harness.detectChanges();
    expect(harness.routeNativeElement?.textContent).toContain('No se puede determinar una comparación confiable');
    detail.showOriginal.set(true); harness.detectChanges();
    expect(harness.routeNativeElement?.querySelector('pre')?.textContent).toContain('{incompleto');
  });
});
