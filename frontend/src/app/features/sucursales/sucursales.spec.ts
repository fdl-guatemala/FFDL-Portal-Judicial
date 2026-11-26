import { provideHttpClient, withInterceptors } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { RouterTestingHarness } from '@angular/router/testing';
import { vi } from 'vitest';
import { apiErrorInterceptor } from '../../core/http/api-error';
import { Session } from '../../core/services/session';
import { TestSession } from '../../core/services/session.testing';
import { SucursalFormComponent } from './sucursal-form';
import { SucursalesListComponent } from './sucursales-list';
import { routes as sucursalesRoutes } from './sucursales.routes';

describe('Módulo real de sucursales', () => {
  let http: HttpTestingController;

  beforeEach(() => {
    TestBed.configureTestingModule({
      providers: [
        provideRouter([
          { path: 'sucursales', component: SucursalesListComponent },
          { path: 'nuevo', component: SucursalFormComponent },
          { path: ':id/editar', component: SucursalFormComponent },
        ]),
        provideHttpClient(withInterceptors([apiErrorInterceptor])),
        provideHttpClientTesting(),
        { provide: Session, useExisting: TestSession },
      ],
    });
    http = TestBed.inject(HttpTestingController);
    TestBed.inject(TestSession).select(1);
  });

  afterEach(() => http.verify());

  it('consulta y filtra el listado real', () => {
    const fixture = TestBed.createComponent(SucursalesListComponent);
    fixture.detectChanges();
    http.expectOne('/api/sucursales').flush([
      { id: 1, codigo: '901', nombre: 'Central' },
      { id: 2, codigo: 'NTE', nombre: 'Norte' },
    ]);
    fixture.componentInstance.search({ target: { value: 'nte' } } as unknown as Event);
    fixture.detectChanges();
    expect(fixture.componentInstance.filtered().map((branch) => branch.id)).toEqual([2]);
    expect(fixture.nativeElement.textContent).toContain('Norte');
    expect(fixture.nativeElement.textContent).not.toContain('Central');
  });

  it('mantiene acciones de edición y eliminación solo para Admin', () => {
    const session = TestBed.inject(TestSession);
    session.profile.set({ ...session.profile(), rol: 'Auditoria', sucursalId: null });
    const fixture = TestBed.createComponent(SucursalesListComponent);
    fixture.detectChanges();
    http.expectOne('/api/sucursales').flush([{ id: 1, codigo: '901', nombre: 'Central' }]);
    fixture.detectChanges();
    expect(fixture.nativeElement.querySelector('a[href="/sucursales/nuevo"]')).toBeNull();
    expect(fixture.nativeElement.querySelector('tbody button.danger')).toBeNull();
    expect(fixture.nativeElement.textContent).toContain('Solo lectura');
  });

  it('confirma eliminación y muestra el mensaje real de referencias del backend', () => {
    const fixture = TestBed.createComponent(SucursalesListComponent);
    fixture.detectChanges();
    http.expectOne('/api/sucursales').flush([{ id: 1, codigo: '901', nombre: 'Central' }]);
    const form = fixture.componentInstance;
    vi.spyOn(form.dialog(), 'open').mockImplementation(() => undefined);
    form.askDelete(form.sucursales()[0]);
    expect(form.dialog().open).toHaveBeenCalledOnce();
    form.remove();
    http
      .expectOne('/api/sucursales/1')
      .flush({ message: 'La sucursal tiene expedientes asociados' }, { status: 409, statusText: 'Conflict' });
    expect(form.error()).toContain('La sucursal tiene expedientes asociados');
  });

  it('crea y edita enviando únicamente los campos definidos por SucursalDto', async () => {
    const harness = await RouterTestingHarness.create();
    const create = await harness.navigateByUrl('/nuevo', SucursalFormComponent);
    create.form.setValue({ codigo: '901', nombre: 'Central' });
    create.submit();
    const post = http.expectOne('/api/sucursales');
    expect(post.request.body).toEqual({ codigo: '901', nombre: 'Central' });
    post.flush({ id: 1, codigo: '901', nombre: 'Central' });
    await harness.fixture.whenStable();
    http.expectOne('/api/sucursales').flush([]);

    await harness.navigateByUrl('/1/editar', SucursalFormComponent);
    http.expectOne('/api/sucursales/1').flush({ id: 1, codigo: '901', nombre: 'Central' });
    harness.detectChanges();
    const root = harness.routeNativeElement!;
    const codigo = root.querySelector<HTMLInputElement>('[formControlName="codigo"]')!;
    const nombre = root.querySelector<HTMLInputElement>('[formControlName="nombre"]')!;
    codigo.value = '902';
    codigo.dispatchEvent(new Event('input'));
    nombre.value = 'Central renovada';
    nombre.dispatchEvent(new Event('input'));
    root.querySelector<HTMLButtonElement>('button[type="submit"]')!.click();
    const put = http.expectOne('/api/sucursales/1');
    expect(put.request.body).toEqual({ codigo: '902', nombre: 'Central renovada' });
    expect(put.request.body.version).toBeUndefined();
    put.flush({ id: 1, codigo: '902', nombre: 'Central renovada' });
  });

  it('conserva la navegación de la subruta de correlativos', () => {
    expect(sucursalesRoutes.some((route) => route.path === 'correlativos')).toBe(true);
    expect(sucursalesRoutes.some((route) => route.path === '')).toBe(true);
  });
});
