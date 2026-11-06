import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { Component } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { RouterTestingHarness } from '@angular/router/testing';
import { Session } from '../../core/services/session';
import { TestSession } from '../../core/services/session.testing';
import { CatalogoEditor } from './catalogo-editor';

@Component({ template: 'listado' })
class CatalogoListadoFake {}

describe('CatalogoEditor', () => {
  beforeEach(() =>
    TestBed.configureTestingModule({
      providers: [
        provideRouter([
          { path: 'nuevo', component: CatalogoEditor, data: { catalog: 'oficiales' } },
          { path: 'nuevo-juicio', component: CatalogoEditor, data: { catalog: 'tipos-juicio' } },
          {
            path: 'nuevo-garantia',
            component: CatalogoEditor,
            data: { catalog: 'tipos-garantia' },
          },
          { path: 'oficiales', component: CatalogoListadoFake },
          { path: 'tipos-juicio', component: CatalogoListadoFake },
          { path: 'tipos-garantia', component: CatalogoListadoFake },
        ]),
        provideHttpClient(),
        provideHttpClientTesting(),
        { provide: Session, useExisting: TestSession },
      ],
    }),
  );

  afterEach(() => TestBed.inject(HttpTestingController).verify());

  it('abre, valida, crea y navega al listado', async () => {
    const harness = await RouterTestingHarness.create();
    await harness.navigateByUrl('/nuevo');
    const input = harness.routeNativeElement!.querySelector<HTMLInputElement>('#nombre')!;
    const form = harness.routeNativeElement!.querySelector('form')!;
    input.value = 'Oficial nuevo';
    input.dispatchEvent(new Event('input'));
    form.dispatchEvent(new Event('submit'));

    const http = TestBed.inject(HttpTestingController);
    const request = http.expectOne('/api/oficiales');
    expect(request.request.method).toBe('POST');
    expect(request.request.body).toEqual({ nombre: 'Oficial nuevo' });
    request.flush({ id: 8, nombre: 'Oficial nuevo' });
    await harness.navigateByUrl('/oficiales');
    expect(harness.routeNativeElement!.textContent).toContain('listado');
    expect(TestBed.inject(TestSession).canWrite('oficiales', true)).toBe(true);
    expect(TestBed.inject(TestSession).profile().rol).toBe('Admin');
  });

  it('rechaza vacío, exceso de longitud y evita el doble envío', async () => {
    const harness = await RouterTestingHarness.create();
    await harness.navigateByUrl('/nuevo');
    const input = harness.routeNativeElement!.querySelector<HTMLInputElement>('#nombre')!;
    const form = harness.routeNativeElement!.querySelector('form')!;

    form.dispatchEvent(new Event('submit'));
    expect(TestBed.inject(HttpTestingController).match('/api/oficiales')).toHaveLength(0);
    input.value = 'x'.repeat(101);
    input.dispatchEvent(new Event('input'));
    form.dispatchEvent(new Event('submit'));
    expect(TestBed.inject(HttpTestingController).match('/api/oficiales')).toHaveLength(0);

    input.value = 'Oficial válido';
    input.dispatchEvent(new Event('input'));
    form.dispatchEvent(new Event('submit'));
    form.dispatchEvent(new Event('submit'));
    const requests = TestBed.inject(HttpTestingController).match('/api/oficiales');
    expect(requests).toHaveLength(1);
    requests[0].flush({}, { status: 409, statusText: 'Conflict' });
  });

  it('envía cada catálogo con su límite de nombre', async () => {
    const harness = await RouterTestingHarness.create();
    const cases = [
      ['/nuevo', '/api/oficiales', '/oficiales', 'Oficial', 100],
      ['/nuevo-juicio', '/api/tiposJuicio', '/tipos-juicio', 'Juicio', 80],
      ['/nuevo-garantia', '/api/tiposGarantia', '/tipos-garantia', 'Garantía', 80],
    ] as const;

    for (const [editorPath, endpoint, listPath, label, max] of cases) {
      await harness.navigateByUrl(editorPath);
      const input = harness.routeNativeElement!.querySelector<HTMLInputElement>('#nombre')!;
      expect(input.maxLength).toBe(max);
      input.value = label;
      input.dispatchEvent(new Event('input'));
      harness.routeNativeElement!.querySelector('form')!.dispatchEvent(new Event('submit'));
      const request = TestBed.inject(HttpTestingController).expectOne(endpoint);
      expect(request.request.body).toEqual({ nombre: label });
      request.flush({ id: 1, nombre: label });
      await harness.navigateByUrl(listPath);
    }
  });

  it('impide guardar a roles sin permiso', async () => {
    const session = TestBed.inject(TestSession);
    const harness = await RouterTestingHarness.create();
    for (const rol of ['Gerente de sucursal', 'Gerencia general', 'Auditoria', 'Jefe de operaciones']) {
      session.profile.set({
        ...session.profile(),
        rol,
        sucursalId: rol === 'Gerente de sucursal' ? 1 : null,
      });
      await harness.navigateByUrl('/nuevo');
      const input = harness.routeNativeElement!.querySelector<HTMLInputElement>('#nombre')!;
      input.value = 'No permitido';
      input.dispatchEvent(new Event('input'));
      harness.routeNativeElement!.querySelector('form')!.dispatchEvent(new Event('submit'));
      expect(TestBed.inject(HttpTestingController).match('/api/oficiales')).toHaveLength(0);
    }
  });
});
