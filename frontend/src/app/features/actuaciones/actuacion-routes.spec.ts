import { TestBed } from '@angular/core/testing';
import { Router, provideRouter } from '@angular/router';
import { RouterTestingHarness } from '@angular/router/testing';
import { provideHttpClient, withInterceptors } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { of } from 'rxjs';
import { vi } from 'vitest';
import { routes } from '../../app.routes';
import { CaseDetail } from '../casos/case-detail';
import { FichaApi } from '../../core/services/ficha-api';
import { RegistroCatalogos } from '../../core/services/registro-catalogos';
import { Session } from '../../core/services/session';
import { TestSession } from '../../core/services/session.testing';
import { apiErrorInterceptor } from '../../core/http/api-error';
import { credentialsInterceptor } from '../../core/http/credentials-interceptor';
import { sessionInterceptor } from '../../core/http/session-interceptor';
import { catalogueFixture, registrationFixture } from '../casos/registro/registro.testing';
import { ActuacionEditor } from './actuacion-editor';

const reads = {
  caso: (id: number) => of({ ...registrationFixture.caso, id }),
  demandado: (id: number) => of({ ...registrationFixture.demandados[0], id }),
  demandados: () => of(registrationFixture.demandados),
  actuaciones: () => of([]),
  documentos: () => of([]),
  grupo: () => of(null),
};
function dialog(e: ActuacionEditor) {
  vi.spyOn(e.confirm()!, 'open').mockImplementation(() => undefined);
  Object.defineProperty(e.confirm()!.dialog().nativeElement, 'close', {
    value: vi.fn(),
    configurable: true,
  });
}
describe('Navegación de las fichas con actuaciones 3G', () => {
  beforeEach(() =>
    TestBed.configureTestingModule({
      providers: [
        provideRouter(routes),
        provideHttpClient(),
        provideHttpClientTesting(),
        { provide: Session, useExisting: TestSession },
        { provide: FichaApi, useFactory: () => Object.assign(new FichaApi(), reads) },
        { provide: RegistroCatalogos, useValue: { load: () => of(catalogueFixture) } },
      ],
    }),
  );
  afterEach(() => {
    TestBed.inject(HttpTestingController).verify({ ignoreCancelled: true });
    TestBed.resetTestingModule();
  });
  for (const url of ['/casos/80', '/casos/registrados/80', '/demandados/90?casoId=80']) {
    it('protege borrador al salir de ' + url, async () => {
      const h = await RouterTestingHarness.create();
      const page = await h.navigateByUrl(url, CaseDetail);
      page.openActuation();
      h.detectChanges();
      const e = page.editor()!;
      dialog(e);
      e.form.patchValue({ fecha: '2026-11-04', descripcion: 'Local' });
      const leaving = h.navigateByUrl('/casos');
      await vi.waitFor(() => expect(e.confirm()!.open).toHaveBeenCalled());
      e.answer(false);
      await leaving;
      expect(TestBed.inject(Router).url).toBe(url);
      expect(e.form.controls.descripcion.value).toBe('Local');
    });
  }
  for (const target of ['/casos/registrados/81', '/casos/registrados/80?tab=general']) {
    it('protege cambios de contexto o pestaña hacia ' + target, async () => {
      const h = await RouterTestingHarness.create();
      const page = await h.navigateByUrl('/casos/registrados/80?tab=actuaciones', CaseDetail);
      page.openActuation();
      h.detectChanges();
      const e = page.editor()!;
      dialog(e);
      e.form.controls.descripcion.setValue('Local');
      const leaving = h.navigateByUrl(target);
      await vi.waitFor(() => expect(e.confirm()!.open).toHaveBeenCalled());
      e.answer(false);
      await leaving;
      expect(TestBed.inject(Router).url).toContain('80?tab=actuaciones');
    });
  }
  it('descarta el borrador solo al aceptar el cambio de pestaña', async () => {
    const h = await RouterTestingHarness.create();
    const page = await h.navigateByUrl('/casos/registrados/80?tab=actuaciones', CaseDetail);
    page.openActuation();
    h.detectChanges();
    const e = page.editor()!;
    dialog(e);
    e.form.controls.descripcion.setValue('Local');
    const leaving = h.navigateByUrl('/casos/registrados/80?tab=general');
    await vi.waitFor(() => expect(e.confirm()!.open).toHaveBeenCalled());
    e.answer(true);
    await leaving;
    h.detectChanges();
    expect(page.editor()).toBeUndefined();
    expect(e.form.controls.descripcion.value).toBe('');
    expect(TestBed.inject(Router).url).toContain('tab=general');
  });
  it('bloquea navegación durante POST y libera logout obligatorio', async () => {
    const h = await RouterTestingHarness.create();
    const page = await h.navigateByUrl('/casos/registrados/80', CaseDetail);
    page.openActuation();
    h.detectChanges();
    const e = page.editor()!;
    dialog(e);
    e.form.patchValue({ fecha: '2026-11-04', descripcion: 'Local' });
    const saving = e.requestSave();
    e.answer(true);
    await saving;
    const r = TestBed.inject(HttpTestingController).expectOne('/api/actuaciones');
    await h.navigateByUrl('/casos');
    expect(TestBed.inject(Router).url).toBe('/casos/registrados/80');
    TestBed.inject(TestSession).authenticated.set(false);
    h.detectChanges();
    expect(page.editorContext()).toBeNull();
    expect(r.cancelled).toBe(true);
    expect(e.form.controls.descripcion.value).toBe('');
  });
});

describe('Actuaciones con sesión e interceptores reales', () => {
  it('POST 401 invalida sesión y borra el borrador', async () => {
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
    const page = await h.navigateByUrl('/casos/registrados/80', CaseDetail);
    page.openActuation();
    h.detectChanges();
    const e = page.editor()!;
    dialog(e);
    e.form.patchValue({ fecha: '2026-11-04', descripcion: 'Privado' });
    const saving = e.requestSave();
    e.answer(true);
    await saving;
    http.expectOne('/api/actuaciones').flush({}, { status: 401, statusText: 'Unauthorized' });
    h.detectChanges();
    await h.fixture.whenStable();
    expect(session.authenticated()).toBe(false);
    expect(e.form.controls.descripcion.value).toBe('');
    expect(TestBed.inject(Router).url).toContain('/login');
    http.verify({ ignoreCancelled: true });
    TestBed.resetTestingModule();
  });
});
