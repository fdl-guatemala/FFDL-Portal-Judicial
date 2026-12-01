import { provideHttpClient, withInterceptors } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { Component } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { provideRouter, Router } from '@angular/router';
import { RouterTestingHarness } from '@angular/router/testing';
import { Session } from '../../core/services/session';
import { TestSession } from '../../core/services/session.testing';
import { CatalogoEditor } from './catalogo-editor';
import { pendingEditGuard } from '../../core/guards/pending-edit';
import { apiErrorInterceptor } from '../../core/http/api-error';
import { esperarNavegacion } from './catalogos.testing';

@Component({ template: 'listado' })
class CatalogoListadoFake {}

describe('CatalogoEditor', () => {
  beforeEach(() =>
    TestBed.configureTestingModule({
      providers: [
        provideRouter([
          ...(['oficiales', 'tipos-juicio', 'tipos-garantia', 'juzgados'] as const).map(
            (catalog) => ({
              path: catalog + '/:id/editar',
              component: CatalogoEditor,
              data: { catalog },
              canDeactivate: [pendingEditGuard],
            }),
          ),
          { path: 'nuevo', component: CatalogoEditor, data: { catalog: 'oficiales' } },
          { path: 'nuevo-juicio', component: CatalogoEditor, data: { catalog: 'tipos-juicio' } },
          {
            path: 'nuevo-garantia',
            component: CatalogoEditor,
            data: { catalog: 'tipos-garantia' },
          },
          { path: 'juzgados', component: CatalogoListadoFake },
          { path: 'oficiales', component: CatalogoListadoFake },
          { path: 'tipos-juicio', component: CatalogoListadoFake },
          { path: 'tipos-garantia', component: CatalogoListadoFake },
        ]),
        provideHttpClient(withInterceptors([apiErrorInterceptor])),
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
    for (const rol of [
      'Gerente de sucursal',
      'Gerencia general',
      'Auditoria',
      'Jefe de operaciones',
    ]) {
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
  async function edit(catalog = 'oficiales') {
    const harness = await RouterTestingHarness.create();
    const editor = await harness.navigateByUrl('/' + catalog + '/8/editar', CatalogoEditor);
    const endpoint = {
      oficiales: 'oficiales',
      'tipos-juicio': 'tiposJuicio',
      'tipos-garantia': 'tiposGarantia',
      juzgados: 'juzgados',
    }[catalog]!;
    TestBed.inject(HttpTestingController)
      .expectOne('/api/' + endpoint + '/8')
      .flush({ id: 8, nombre: 'Original' }, { headers: { ETag: '"revision"' } });
    harness.detectChanges();
    vi.spyOn(editor.confirm(), 'open').mockImplementation(() => undefined);
    return { harness, editor, endpoint: '/api/' + endpoint + '/8' };
  }

  for (const catalog of ['oficiales', 'tipos-juicio', 'tipos-garantia', 'juzgados']) {
    for (const rol of ['Admin', 'Asistente', 'Asesor legal']) {
      it('carga, confirma y edita ' + catalog + ' como ' + rol, async () => {
        const session = TestBed.inject(TestSession);
        session.profile.set({ ...session.profile(), rol, sucursalId: rol === 'Admin' ? null : 1 });
        const { harness, editor, endpoint } = await edit(catalog);
        expect(editor.name()).toBe('Original');
        expect(
          harness.routeNativeElement!.querySelector<HTMLInputElement>('#identificador')!.readOnly,
        ).toBe(true);
        editor.name.set('Modificado');
        editor.save(new Event('submit'));
        expect(editor.confirm().open).toHaveBeenCalledOnce();
        expect(editor.dialogMessage()).toContain('expedientes relacionados');
        TestBed.inject(HttpTestingController).expectNone(endpoint);
        editor.confirmed();
        editor.save(new Event('submit'));
        const request = TestBed.inject(HttpTestingController).expectOne(endpoint);
        expect(request.request.method).toBe('PUT');
        expect(request.request.headers.get('If-Match')).toBe('"revision"');
        expect(request.request.body).toEqual({ nombre: 'Modificado' });
        const router = TestBed.inject(Router);
        const navigation = esperarNavegacion(router, '/' + catalog);
        request.flush({ id: 8, nombre: 'Modificado' });
        await navigation;
        expect(router.url).toBe('/' + catalog);
      });
    }
    it('valida vacío y longitud máxima de ' + catalog, async () => {
      const { editor, endpoint } = await edit(catalog);
      for (const name of [
        '',
        ' ',
        'x'.repeat(catalog === 'juzgados' ? 151 : catalog === 'oficiales' ? 101 : 81),
      ]) {
        editor.name.set(name);
        editor.save(new Event('submit'));
        TestBed.inject(HttpTestingController).expectNone(endpoint);
        expect(editor.error()).toContain('válido');
      }
    });
  }

  it('cancelar confirmación conserva el borrador y no escribe', async () => {
    const { editor, endpoint } = await edit();
    editor.name.set('Borrador');
    editor.save(new Event('submit'));
    editor.dismissed();
    expect(editor.name()).toBe('Borrador');
    TestBed.inject(HttpTestingController).expectNone(endpoint);
  });

  it('protege navegación y recarga; permite salir solo al confirmar descarte', async () => {
    const { editor } = await edit();
    editor.name.set('Borrador');
    const event = new Event('beforeunload', { cancelable: true }) as BeforeUnloadEvent;
    editor.beforeUnload(event);
    expect(event.defaultPrevented).toBe(true);
    const router = TestBed.inject(Router);
    const open = vi.mocked(editor.confirm().open);
    const waitForOpen = () => new Promise<void>((resolve) => open.mockImplementationOnce(resolve));
    const beforeCancel = waitForOpen();
    const cancel = router.navigateByUrl('/oficiales');
    await beforeCancel;
    expect(open).toHaveBeenCalledOnce();
    editor.dismissed();
    expect(await cancel).toBe(false);
    const beforeLeave = waitForOpen();
    const leave = router.navigateByUrl('/oficiales');
    await beforeLeave;
    expect(open).toHaveBeenCalledTimes(2);
    editor.confirmed();
    expect(await leave).toBe(true);
  });

  for (const status of [400, 401, 403, 409, 412, 428, 500, 0]) {
    it('conserva borrador ante HTTP ' + status + ' sin reintentar PUT', async () => {
      const { editor, endpoint } = await edit();
      editor.name.set('Borrador');
      editor.save(new Event('submit'));
      editor.confirmed();
      const request = TestBed.inject(HttpTestingController).expectOne(endpoint);
      if (status) request.flush({}, { status, statusText: 'Error' });
      else request.error(new ProgressEvent('error'));
      expect(editor.name()).toBe('Borrador');
      expect(editor.error()).not.toBe('');
      expect(editor.saving()).toBe(false);
      TestBed.inject(HttpTestingController).expectNone(endpoint);
    });
  }

  for (const rol of [
    'Gerente de sucursal',
    'Gerencia general',
    'Auditoria',
    'Jefe de operaciones',
  ]) {
    it('deniega carga y edición a ' + rol, async () => {
      const session = TestBed.inject(TestSession);
      session.profile.set({ ...session.profile(), rol, sucursalId: 1 });
      const harness = await RouterTestingHarness.create();
      const editor = await harness.navigateByUrl('/oficiales/8/editar', CatalogoEditor);
      editor.name.set('No permitido');
      editor.save(new Event('submit'));
      TestBed.inject(HttpTestingController).expectNone('/api/oficiales/8');
      expect(editor.error()).toContain('permiso');
    });
  }

  it('no permite guardar tras fallo de carga', async () => {
    const harness = await RouterTestingHarness.create();
    const editor = await harness.navigateByUrl('/oficiales/8/editar', CatalogoEditor);
    TestBed.inject(HttpTestingController)
      .expectOne('/api/oficiales/8')
      .flush({}, { status: 404, statusText: 'Not found' });
    expect(editor.etag()).toBe('');
    expect(editor.loading()).toBe(false);
    editor.name.set('Borrador');
    editor.save(new Event('submit'));
    TestBed.inject(HttpTestingController).expectNone('/api/oficiales/8');
  });
});
