import { provideHttpClient, withInterceptors } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { Router, provideRouter } from '@angular/router';
import { RouterTestingHarness } from '@angular/router/testing';
import { vi } from 'vitest';
import { of } from 'rxjs';
import { routes } from '../../app.routes';
import { Login } from '../../features/auth/login';
import { apiErrorInterceptor } from '../http/api-error';
import { credentialsInterceptor } from '../http/credentials-interceptor';
import { sessionInterceptor } from '../http/session-interceptor';
import { Session } from '../services/session';
import { CasosConsultaApi } from '../services/casos-consulta-api';
import { adminGuard, authGuard, permissionGuard } from './access';
import { RegistroCatalogos } from '../services/registro-catalogos';
import { catalogueFixture, registrationFixture } from '../../features/casos/registro/registro.testing';

describe('Recarga de rutas con recuperación de sesión pendiente', () => {
  let http: HttpTestingController;
  let session: Session;
  let router: Router;
  const identity = (rol = 'Admin') => ({
    id: 11,
    nombre: 'Prueba de recuperación',
    correo: 'fixture@example.test',
    rolId: rol === 'Admin' ? 1 : 2,
    rol,
    sucursalId: rol === 'Asistente' ? 7 : null,
  });
  const response = (rol = 'Admin') => ({
    usuario: identity(rol),
    expiresAt: new Date(Date.now() + 3600000).toISOString(),
    persistente: false,
  });

  beforeEach(() => {
    sessionStorage.clear();
    // Keep tests independent of browser tabs and other test workers.
    vi.stubGlobal('BroadcastChannel', undefined);
    TestBed.configureTestingModule({
      providers: [
        provideRouter(routes),
        provideHttpClient(
          withInterceptors([apiErrorInterceptor, credentialsInterceptor, sessionInterceptor]),
        ),
        provideHttpClientTesting(),
        { provide: RegistroCatalogos, useValue: { load: () => of(catalogueFixture) } },
        {
          provide: CasosConsultaApi,
          useValue: {
            load: () =>
              of({
                casos: [],
                demandados: [],
                grupos: [],
                catalogos: {
                  sucursalId: [],
                  estadoId: [],
                  tipoGarantiaId: [],
                  tipoJuicioId: [],
                  oficialId: [],
                },
              }),
          },
        },
      ],
    });
    http = TestBed.inject(HttpTestingController);
    session = TestBed.inject(Session);
    router = TestBed.inject(Router);
  });
  afterEach(() => {
    http.verify();
    TestBed.resetTestingModule();
    sessionStorage.clear();
    vi.unstubAllGlobals();
  });

  for (const [rol, url] of [
    ['Admin', '/dashboard'],
    ['Admin', '/panel-control?origen=recarga#panel'],
    ['Admin', '/usuarios'],
    ['Admin', '/casos/registrados/80?origen=recarga#general'],
    ['Asistente', '/dashboard'],
    ['Asistente', '/casos/registrados/80?origen=recarga#general'],
  ]) {
    it(`${rol} conserva ${url} después de un 200 retrasado`, async () => {
      const harness = await RouterTestingHarness.create();
      let finished = false;
      const navigation = harness.navigateByUrl(url).then(() => {
        finished = true;
      });
      await vi.waitFor(() => expect(session.recovering()).toBe(true));
      expect(finished).toBe(false);
      expect(session.user()).toBeNull();
      // expectOne also detects duplicated recovery requests from concurrent guards.
      http.expectOne('/api/auth/me').flush(response(rol));
      if (rol === 'Asistente')
        http.expectOne('/api/sucursales/7').flush({ id: 7, nombre: 'Sucursal autorizada' });
      await navigation;
      if (url.startsWith('/panel-control')) {
        for (const endpoint of ['casos', 'demandados', 'actuaciones', 'documentos', 'sucursales']) {
          http.expectOne('/api/' + endpoint).flush([]);
        }
      }
      if (url === '/usuarios') {
        http.expectOne('/api/sucursales').flush([]);
        http.expectOne('/api/roles').flush([]);
        http.expectOne('/api/usuarios').flush([]);
      }
      if (url.startsWith('/casos/'))
        http.expectOne('/api/casos/80').flush({}, { status: 404, statusText: 'Not found' });
      expect(router.url).toBe(url);
      expect(session.profile()).toEqual(identity(rol));
      http.expectNone('/api/auth/me');
    });
  }

  for (const preview of [false, true]) {
    for (const rol of ['Admin', 'Asistente', 'Asesor legal', 'Gerente de sucursal', 'Gerencia general', 'Auditoria', 'Jefe de operaciones']) {
      it(`abre ficha por URL tras me retrasado: ${rol}, vista previa=${preview}`, async () => {
        const global = ['Admin', 'Gerencia general', 'Auditoria', 'Jefe de operaciones'].includes(rol);
        const harness = await RouterTestingHarness.create();
        const url = '/demandados/90?casoId=80#general';
        const navigation = harness.navigateByUrl(url);
        await vi.waitFor(() => expect(session.recovering()).toBe(true));
        http.expectNone('/api/demandados/90');
        http.expectOne('/api/auth/me').flush({
          ...response(),
          usuario: preview ? identity() : { ...identity(rol), sucursalId: global ? null : 1 },
          vistaPrevia: preview ? { disponible: true, activa: true, rolId: 2, rol, sucursalId: global ? null : 1, revision: 'r1' } : undefined,
        });
        if (!global) http.expectOne('/api/sucursales/1').flush(catalogueFixture.sucursalId[0]);
        await navigation;
        const person = http.expectOne('/api/demandados/90');
        expect(person.request.headers.get('X-FFDL-Context')).toBe(preview ? 'r1' : null);
        person.flush(registrationFixture.demandados[0]);
        http.expectOne('/api/casos/80').flush(registrationFixture.caso);
        http.expectOne('/api/actuaciones?casoId=80&demandadoId=90').flush([]);
        http.expectOne('/api/documentos?casoId=80').flush([]);
        harness.detectChanges();
        expect(router.url).toBe(url);
        expect(harness.routeNativeElement?.textContent).toContain('Persona real');
        expect(session.canWrite('demandados')).toBe(!preview && ['Admin', 'Asistente', 'Asesor legal'].includes(rol));
        if (preview) {
          expect(session.user()?.rol).toBe('Admin');
          expect(session.canVisit('/demandados/90/editar')).toBe(false);
          expect(session.canVisit('/demandados/nuevo')).toBe(false);
          expect(session.canVisit('/demandados')).toBe(false);
        }
      });
    }
  }

  it('todos los guards esperan y comparten la recuperación incluso usados independientemente', () => {
    const results: unknown[] = [];
    for (const guard of [authGuard, permissionGuard, adminGuard]) {
      const result = TestBed.runInInjectionContext(() =>
        guard({ routeConfig: { path: 'usuarios' } } as never, { url: '/usuarios' } as never),
      );
      (result as import('rxjs').Observable<unknown>).subscribe((value) => results.push(value));
    }
    expect(results).toEqual([]);
    http.expectOne('/api/auth/me').flush(response());
    expect(results).toEqual([true, true, true]);
  });

  it('401 lleva al login con la URL completa y no repite me', async () => {
    const harness = await RouterTestingHarness.create();
    const url = '/casos/registrados/80?origen=recarga#general';
    const navigation = harness.navigateByUrl(url);
    await vi.waitFor(() => expect(session.recovering()).toBe(true));
    http.expectOne('/api/auth/me').flush({}, { status: 401, statusText: 'Unauthorized' });
    await navigation;
    expect(router.parseUrl(router.url).queryParams['returnUrl']).toBe(url);
    expect(router.url.startsWith('/login?')).toBe(true);
    expect(session.connectionError()).toBe('');
    expect(session.user()).toBeNull();
    http.expectNone('/api/auth/me');
  });

  it('fallo de conexión muestra recuperación sin duplicar me y reintenta el destino completo', async () => {
    const harness = await RouterTestingHarness.create();
    const url = '/panel-control?origen=recarga&filtro=activo#panel';
    const navigation = harness.navigateByUrl(url);
    await vi.waitFor(() => expect(session.recovering()).toBe(true));
    http.expectOne('/api/auth/me').error(new ProgressEvent('error'));
    await navigation;
    harness.detectChanges();
    expect(router.parseUrl(router.url).queryParams['returnUrl']).toBe(url);
    expect(session.connectionError()).toContain('recuperar');
    expect(harness.routeNativeElement?.textContent).toContain('Reintentar recuperación');
    expect(harness.routeNativeElement?.textContent).not.toContain('La sesión finalizó');
    http.expectNone('/api/auth/me');
    const login = harness.routeDebugElement!.componentInstance as Login;
    login.retryRecovery();
    login.retryRecovery();
    const retry = http.expectOne('/api/auth/me');
    expect(router.url.startsWith('/login?')).toBe(true);
    retry.flush(response());
    await harness.fixture.whenStable();
    for (const endpoint of ['casos', 'demandados', 'actuaciones', 'documentos', 'sucursales']) {
      http.expectOne('/api/' + endpoint).flush([]);
    }
    expect(router.url).toBe(url);
    expect(session.connectionError()).toBe('');
    http.expectNone('/api/auth/me');
  });

  it('un usuario recuperado recibe acceso denegado en una ruta realmente prohibida', async () => {
    const harness = await RouterTestingHarness.create();
    const navigation = harness.navigateByUrl('/usuarios');
    await vi.waitFor(() => expect(session.recovering()).toBe(true));
    http.expectOne('/api/auth/me').flush(response('Asistente'));
    http.expectOne('/api/sucursales/7').flush({ id: 7, nombre: 'Autorizada' });
    await navigation;
    expect(router.url).toBe('/acceso-denegado');
    expect(session.valid()).toBe(true);
    http.expectNone('/api/auth/me');
  });

  it('el guard de invitado conserva un retorno autorizado completo', async () => {
    const harness = await RouterTestingHarness.create();
    const url = '/panel-control?origen=login#panel';
    const navigation = harness.navigateByUrl(`/login?returnUrl=${encodeURIComponent(url)}`);
    await vi.waitFor(() => expect(session.recovering()).toBe(true));
    http.expectOne('/api/auth/me').flush(response());
    await navigation;
    expect(router.url).toBe(url);
    for (const endpoint of ['casos', 'demandados', 'actuaciones', 'documentos', 'sucursales']) {
      http.expectOne('/api/' + endpoint).flush([]);
    }
  });
});
