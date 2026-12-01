import { TestBed } from '@angular/core/testing';
import { Router, provideRouter } from '@angular/router';
import { RouterTestingHarness } from '@angular/router/testing';
import { provideHttpClient, withInterceptors } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { of } from 'rxjs';
import { vi } from 'vitest';
import { routes } from '../../../app.routes';
import { FichaApi } from '../../../core/services/ficha-api';
import { RegistroCatalogos } from '../../../core/services/registro-catalogos';
import { Session } from '../../../core/services/session';
import { TestSession } from '../../../core/services/session.testing';
import { apiErrorInterceptor } from '../../../core/http/api-error';
import { credentialsInterceptor } from '../../../core/http/credentials-interceptor';
import { sessionInterceptor } from '../../../core/http/session-interceptor';
import { permittedDestination } from '../../../core/services/permissions';
import { catalogueFixture, registrationFixture } from '../registro/registro.testing';
import { RecordEditor } from './record-editor';

const reads = {
  caso: vi.fn((id: number) => of({ ...registrationFixture.caso, id })),
  demandado: vi.fn((id: number) => of({ ...registrationFixture.demandados[0], id, casoId: 80 })),
  demandados: () => of(registrationFixture.demandados),
  actuaciones: () => of([]),
  documentos: () => of([]),
  grupo: () => of(null),
};
describe('Rutas reales y abandono 3F', () => {
  beforeEach(() => {
    reads.caso.mockClear();
    reads.demandado.mockClear();
    TestBed.configureTestingModule({
      providers: [
        provideRouter(routes),
        provideHttpClient(),
        provideHttpClientTesting(),
        { provide: Session, useExisting: TestSession },
        { provide: FichaApi, useFactory: () => Object.assign(new FichaApi(), reads) },
        { provide: RegistroCatalogos, useValue: { load: () => of(catalogueFixture) } },
      ],
    });
  });
  afterEach(() => TestBed.resetTestingModule());
  function dialog(editor: RecordEditor) {
    vi.spyOn(editor.confirm()!, 'open').mockImplementation(() => undefined);
    Object.defineProperty(editor.confirm()!.dialog().nativeElement, 'close', {
      value: vi.fn(),
      configurable: true,
    });
  }
  it('abre ambas rutas canónicas con datos reales sin mocks de aplicación', async () => {
    const h = await RouterTestingHarness.create();
    const caso = await h.navigateByUrl('/casos/registrados/80/editar', RecordEditor);
    expect(caso.record()?.caso.id).toBe(80);
    const person = await h.navigateByUrl(
      '/casos/registrados/80/demandados/90/editar',
      RecordEditor,
    );
    expect(person.record()?.person?.id).toBe(90);
    expect(h.routeNativeElement?.textContent).not.toContain('Operación simulada');
  });
  it('redirige rutas antiguas a los editores reales canónicos', async () => {
    const h = await RouterTestingHarness.create();
    await h.navigateByUrl('/casos/80/editar');
    expect(TestBed.inject(Router).url).toBe('/casos/registrados/80/editar');
    await h.navigateByUrl('/demandados/90/editar');
    await h.fixture.whenStable();
    expect(TestBed.inject(Router).url).toBe('/casos/registrados/80/demandados/90/editar');
    expect(reads.demandado).toHaveBeenCalledWith(90);
  });
  it('no abandona el editor con cambios hasta confirmar, incluso al cambiar solo el ID', async () => {
    const h = await RouterTestingHarness.create();
    const editor = await h.navigateByUrl('/casos/registrados/80/editar', RecordEditor);
    dialog(editor);
    editor.caseForm.controls.juzgado.setValue('Local');
    const rejected = h.navigateByUrl('/casos/registrados/81/editar');
    await vi.waitFor(() => expect(editor.confirm()!.open).toHaveBeenCalled());
    editor.answer(false);
    await rejected;
    expect(TestBed.inject(Router).url).toBe('/casos/registrados/80/editar');
    expect(editor.caseForm.controls.juzgado.value).toBe('Local');
    const accepted = h.navigateByUrl('/casos/registrados/81/editar');
    await vi.waitFor(() => expect(editor.confirm()!.open).toHaveBeenCalledTimes(2));
    editor.answer(true);
    await accepted;
    expect(TestBed.inject(Router).url).toBe('/casos/registrados/81/editar');
    expect(editor.record()?.caso.id).toBe(81);
    expect(editor.caseForm.controls.juzgado.value).not.toBe('Local');
  });
  for (const rol of ['Gerencia general', 'Auditoria']) {
    it('deniega URL directa a ' + rol + ' antes de consultar registros', async () => {
      const session = TestBed.inject(TestSession);
      session.profile.set({ ...session.profile(), rol });
      const h = await RouterTestingHarness.create();
      await h.navigateByUrl('/casos/registrados/80/demandados/90/editar');
      expect(TestBed.inject(Router).url).toBe('/acceso-denegado');
      expect(reads.caso).not.toHaveBeenCalled();
      expect(reads.demandado).not.toHaveBeenCalled();
    });
  }
  it('conserva el destino real para autenticarse después de recargar', async () => {
    TestBed.inject(TestSession).authenticated.set(false);
    const h = await RouterTestingHarness.create();
    await h.navigateByUrl('/casos/registrados/80/demandados/90/editar');
    const router = TestBed.inject(Router);
    expect(router.url.startsWith('/login?')).toBe(true);
    expect(router.parseUrl(router.url).queryParams['returnUrl']).toBe(
      '/casos/registrados/80/demandados/90/editar',
    );
  });
  it('reconoce rutas nuevas con la misma matriz de roles y rechaza variantes ambiguas', () => {
    const session = TestBed.inject(TestSession),
      user = session.profile();
    for (const path of [
      '/casos/registrados/80/editar',
      '/casos/registrados/80/demandados/90/editar',
    ]) {
      expect(permittedDestination(path, user)).toBe(true);
      expect(permittedDestination(path, { ...user, rol: 'Auditoria' })).toBe(false);
      expect(permittedDestination(path, { ...user, rol: 'Asistente', sucursalId: null })).toBe(
        false,
      );
    }
    for (const path of [
      '/casos/registrados/0/editar',
      '/casos/registrados/80/demandados/0/editar',
      '/casos/registrados/80/editar/extra',
      '//casos/registrados/80/editar',
    ])
      expect(permittedDestination(path, user)).toBe(false);
  });
});

describe('PUT 401 con sesión e interceptores reales de 3B', () => {
  it('cierra sesión y descarta el borrador sin diálogo ni restauración', async () => {
    TestBed.configureTestingModule({
      providers: [
        provideRouter(routes),
        provideHttpClient(
          withInterceptors([apiErrorInterceptor, credentialsInterceptor, sessionInterceptor]),
        ),
        provideHttpClientTesting(),
        { provide: FichaApi, useFactory: () => Object.assign(new FichaApi(), reads) },
        { provide: RegistroCatalogos, useValue: { load: () => of(catalogueFixture) } },
      ],
    });
    const http = TestBed.inject(HttpTestingController),
      session = TestBed.inject(Session);
    session.login({ correo: 'fixture@example.test', contrasena: 'solo-fixture' }).subscribe();
    http.expectOne('/api/auth/csrf').flush(null);
    http
      .expectOne('/api/auth/login')
      .flush({ expiresAt: new Date(Date.now() + 3600000).toISOString(), persistente: false });
    http.expectOne('/api/auth/me').flush({
      expiresAt: new Date(Date.now() + 3600000).toISOString(),
      persistente: false,
      usuario: {
        id: 11,
        nombre: 'Prueba',
        correo: 'fixture@example.test',
        rol: 'Admin',
        rolId: 1,
        sucursalId: null,
      },
    });
    const h = await RouterTestingHarness.create();
    const editor = await h.navigateByUrl(
      '/casos/registrados/80/demandados/90/editar',
      RecordEditor,
    );
    editor.personForm.controls.nombre.setValue('Borrador privado');
    await editor.requestSave();
    http.expectOne('/api/demandados/90').flush({}, { status: 401, statusText: 'Unauthorized' });
    await h.fixture.whenStable();
    expect(session.authenticated()).toBe(false);
    expect(TestBed.inject(Router).url.startsWith('/login')).toBe(true);
    expect(h.routeNativeElement?.textContent).not.toContain('Borrador privado');
    expect(editor.record()).toBeNull();
    expect(editor.personForm.controls.nombre.value).not.toBe('Borrador privado');
    http.verify();
    TestBed.resetTestingModule();
  });
});
