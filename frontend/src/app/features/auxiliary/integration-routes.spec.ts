import { TestBed } from '@angular/core/testing';
import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { Router, provideRouter } from '@angular/router';
import { RouterTestingHarness } from '@angular/router/testing';
import { of } from 'rxjs';
import { routes } from '../../app.routes';
import { App } from '../../app';
import { IntegrationPage } from './integration-page';
import { MockStore } from '../../core/services/mock-store';
import { Session } from '../../core/services/session';
import { TestSession } from '../../core/services/session.testing';
import { RegistroCatalogos } from '../../core/services/registro-catalogos';
import { CaseSummary } from '../casos/case-summary';
import { catalogueFixture, registrationFixture } from '../casos/registro/registro.testing';
import { SucursalesListComponent } from '../sucursales/sucursales-list';

const modules = ['documentos', 'roles'];
const catalogues = ['estados', 'oficiales', 'tipos-juicio', 'tipos-garantia'];
const pendingUrls = [
  ...modules.flatMap((module) =>
    ['', '/nuevo', '/2147483647', '/2147483647/editar'].map((suffix) => '/' + module + suffix),
  ),
  '/demandados',
  '/demandados/nuevo',
];
const flushPanelRequests = (http: HttpTestingController) => {
  http.expectOne('/api/casos').flush([]);
  http.expectOne('/api/demandados').flush([]);
  http.expectOne('/api/actuaciones').flush([]);
  http.expectOne('/api/documentos').flush([]);
  http.match('/api/sucursales').forEach((request) => request.flush([]));
};

describe('Bloque 1: navegación sin simulación operativa', () => {
  beforeEach(() =>
    TestBed.configureTestingModule({
      providers: [
        provideRouter(routes),
        provideHttpClient(),
        provideHttpClientTesting(),
        { provide: Session, useExisting: TestSession },
        {
          provide: MockStore,
          useFactory: () => {
            throw new Error('Una ruta operativa intentó cargar MockStore');
          },
        },
        { provide: RegistroCatalogos, useValue: {
          load: () => of(catalogueFixture), filtrosResumen: () => of(catalogueFixture),
        } },
      ],
    }),
  );
  afterEach(() => {
    try {
      TestBed.inject(HttpTestingController).verify();
    } finally {
      TestBed.resetTestingModule();
    }
  });

  it('renderiza sucursales con su componente real y no como integración', async () => {
    const h = await RouterTestingHarness.create();
    await h.navigateByUrl('/sucursales', SucursalesListComponent);
    TestBed.inject(HttpTestingController)
      .expectOne('/api/sucursales')
      .flush([{ id: 1, codigo: '901', nombre: 'Central' }]);
    h.detectChanges();
    expect(h.routeNativeElement?.textContent).toContain('Sucursales');
    expect(h.routeNativeElement?.textContent).not.toContain('Funcionalidad en integración');
  });

  for (const url of pendingUrls) {
    it('conserva URL y aísla datos/formularios antiguos: ' + url, async () => {
      const h = await RouterTestingHarness.create();
      await h.navigateByUrl(url + '?casoId=1&demandadoId=2', IntegrationPage);
      expect(TestBed.inject(Router).url).toBe(url + '?casoId=1&demandadoId=2');
      const el = h.routeNativeElement!;
      expect(el.textContent).toContain('Funcionalidad en integración');
      expect(el.querySelector('table,form,input,textarea,select,.metrics')).toBeNull();
      expect(el.textContent).not.toMatch(
        /Juzgado de ejemplo|Demandado A|simulado\/|Datos ficticios|Operación simulada/,
      );
      const links = [...el.querySelectorAll('a')].map((a) => a.getAttribute('href'));
      expect(links).toEqual(['/casos', '/dashboard', '/casos/nuevo']);
      TestBed.inject(HttpTestingController).expectNone(() => true);
    });
  }

  for (const catalogue of catalogues) {
    it(`consulta el listado real de ${catalogue} sin MockStore`, async () => {
      const h = await RouterTestingHarness.create();
      await h.navigateByUrl('/' + catalogue);
      const http = TestBed.inject(HttpTestingController);
      const request = http.expectOne(
        '/api/' +
          (catalogue === 'tipos-juicio'
            ? 'tiposJuicio'
            : catalogue === 'tipos-garantia'
              ? 'tiposGarantia'
              : catalogue),
      );
      request.flush(
        catalogue === 'estados'
          ? [{ id: 1, nombre: 'Activo', esFinal: false }]
          : [{ id: 1, nombre: 'Registro' }],
      );
      h.detectChanges();
      expect(h.routeNativeElement?.querySelector('h1')).toBeTruthy();
      expect(h.routeNativeElement?.querySelector('table')).toBeTruthy();
      expect(h.routeNativeElement?.textContent).not.toContain('Funcionalidad en integración');
    });

    for (const suffix of ['/nuevo', '/1', '/1/editar']) {
      it(`${['/nuevo', '/1/editar'].includes(suffix) && catalogue !== 'estados' ? 'abre' : 'redirige'} ${catalogue}${suffix}`, async () => {
        const h = await RouterTestingHarness.create();
        await h.navigateByUrl('/' + catalogue + suffix);
        if (suffix === '/1/editar' && catalogue !== 'estados') {
          expect(TestBed.inject(Router).url).toBe('/' + catalogue + suffix);
          const endpoint =
            catalogue === 'tipos-juicio'
              ? 'tiposJuicio'
              : catalogue === 'tipos-garantia'
                ? 'tiposGarantia'
                : catalogue;
          TestBed.inject(HttpTestingController)
            .expectOne('/api/' + endpoint + '/1')
            .flush({ id: 1, nombre: 'Registro' }, { headers: { ETag: '"revision"' } });
          h.detectChanges();
          expect(h.routeNativeElement?.querySelector('form')).toBeTruthy();
          return;
        }
        if (suffix === '/nuevo' && catalogue !== 'estados') {
          expect(TestBed.inject(Router).url).toBe('/' + catalogue + '/nuevo');
          expect(h.routeNativeElement?.querySelector('form')).toBeTruthy();
          return;
        }
        expect(TestBed.inject(Router).url).toBe('/' + catalogue);
        const http = TestBed.inject(HttpTestingController);
        http
          .expectOne(
            '/api/' +
              (catalogue === 'tipos-juicio'
                ? 'tiposJuicio'
                : catalogue === 'tipos-garantia'
                  ? 'tiposGarantia'
                  : catalogue),
          )
          .flush([]);
        h.detectChanges();
        expect(h.routeNativeElement?.querySelector('form')).toBeNull();
      });
    }
  }

  it('permite lectura de catálogos a los roles lectores y exige autenticación', async () => {
    const h = await RouterTestingHarness.create();
    const session = TestBed.inject(TestSession);
    const http = TestBed.inject(HttpTestingController);
    for (const rol of readers) {
      session.profile.set({ ...session.profile(), rol, sucursalId: rol === 'Admin' ? null : 1 });
      for (const catalogue of catalogues) {
        await h.navigateByUrl('/' + catalogue);
        expect(TestBed.inject(Router).url).toBe('/' + catalogue);
        const endpoint =
          catalogue === 'tipos-juicio'
            ? 'tiposJuicio'
            : catalogue === 'tipos-garantia'
              ? 'tiposGarantia'
              : catalogue;
        http.expectOne('/api/' + endpoint).flush([]);
      }
    }
    session.authenticated.set(false);
    await h.navigateByUrl('/estados');
    expect(TestBed.inject(Router).url).toContain('/login?');
    http.expectNone('/api/estados');
  }, 20000);

  const readers = [
    'Admin',
    'Asistente',
    'Asesor legal',
    'Gerente de sucursal',
    'Jefe de operaciones',
    'Gerencia general',
    'Auditoria',
  ];
  for (const rol of readers) {
    it(
      'mantiene permisos de rutas para ' + rol,
      async () => {
        const session = TestBed.inject(TestSession);
        session.profile.set({ ...session.profile(), rol, sucursalId: rol === 'Admin' ? null : 1 });
        const h = await RouterTestingHarness.create();
        for (const url of pendingUrls) {
          const module = url.split('/')[1];
          const writing = url.endsWith('/nuevo') || url.endsWith('/editar');
          const adminOnly = ['usuarios', 'auditoria'].includes(module);
          const catalogue = ['roles', 'sucursales', ...catalogues].includes(module);
          const editor = ['Admin', 'Asistente', 'Asesor legal'].includes(rol);
          const allowed =
            rol === 'Admin' ||
            (!adminOnly &&
              (!writing ||
                (!catalogue && editor && !(module === 'grupos' && url.endsWith('/nuevo')))));
          await h.navigateByUrl(url);
          expect(TestBed.inject(Router).url, url).toBe(allowed ? url : '/acceso-denegado');
          if (allowed && catalogues.includes(module)) {
            const endpoint =
              module === 'tipos-juicio'
                ? 'tiposJuicio'
                : module === 'tipos-garantia'
                  ? 'tiposGarantia'
                  : module;
            TestBed.inject(HttpTestingController)
              .expectOne('/api/' + endpoint)
              .flush([]);
            h.detectChanges();
            expect(h.routeNativeElement?.querySelector('table, input')).toBeTruthy();
          } else if (allowed) {
            expect(h.routeNativeElement?.textContent).toContain('Funcionalidad en integración');
            expect(!!h.routeNativeElement?.querySelector('a[href="/casos/nuevo"]')).toBe(editor);
          }
        }
        TestBed.inject(HttpTestingController).expectNone(() => true);
      },
      20000,
    );
  }

  it('conserva la falta de acceso judicial para operativo sin sucursal', async () => {
    const session = TestBed.inject(TestSession);
    session.profile.set({ ...session.profile(), rol: 'Asistente', sucursalId: null });
    const h = await RouterTestingHarness.create();
    for (const url of ['/usuarios', '/auditoria']) {
      await h.navigateByUrl(url);
      expect(TestBed.inject(Router).url).toBe('/acceso-denegado');
    }
    await h.navigateByUrl('/roles');
    expect(h.routeNativeElement?.textContent).toContain('Funcionalidad en integración');
    expect(h.routeNativeElement?.querySelector('a')).toBeNull();
  });
  it('mantiene el retorno al login sin cargar módulos simulados', async () => {
    TestBed.inject(TestSession).authenticated.set(false);
    const h = await RouterTestingHarness.create();
    await h.navigateByUrl('/actuaciones/1/editar');
    const router = TestBed.inject(Router);
    expect(router.url).toContain('/login?');
    expect(router.parseUrl(router.url).queryParams['returnUrl']).toBe('/actuaciones/1/editar');
  });
  it('actualiza el título entre destinos pendientes sin mostrar datos ni IDs de URL', async () => {
    const h = await RouterTestingHarness.create();
    await h.navigateByUrl('/roles/1/editar');
    expect(h.routeNativeElement?.querySelector('h1')?.textContent).toBe('Roles');
    await h.navigateByUrl('/documentos/2');
    expect(h.routeNativeElement?.querySelector('h1')?.textContent).toBe('Documentos');
    expect(h.routeNativeElement?.querySelectorAll('a[href*="/2"]')).toHaveLength(0);
  });
  it('el panel muestra indicadores reales provenientes de la API', async () => {
    const h = await RouterTestingHarness.create();
    await h.navigateByUrl('/panel-control');
    const http = TestBed.inject(HttpTestingController);
    http.expectOne('/api/casos').flush([registrationFixture.caso]);
    http.expectOne('/api/demandados').flush(registrationFixture.demandados);
    http.expectOne('/api/actuaciones').flush([]);
    http.expectOne('/api/documentos').flush([]);
    http.expectOne('/api/sucursales').flush([{ id: 1, codigo: 'CEN', nombre: 'Central' }]);
    await h.fixture.whenStable();
    expect(h.routeNativeElement?.querySelector('h1')?.textContent).toContain('Panel de control');
    expect(h.routeNativeElement?.textContent).toContain('Total autorizado');
    expect(h.routeNativeElement?.textContent).toContain('Actividad reciente por sucursal');
    expect(h.routeNativeElement?.textContent).toContain('Pendientes de seguimiento');
    expect(h.routeNativeElement?.querySelectorAll('.metrics .card')).toHaveLength(4);
  });

  it('el menú omite enlaces contextuales que requieren seleccionar expediente', async () => {
    const fixture = TestBed.createComponent(App),
      router = TestBed.inject(Router);
    await router.navigateByUrl('/panel-control');
    await fixture.whenStable();
    flushPanelRequests(TestBed.inject(HttpTestingController));
    await fixture.whenStable();
    expect(fixture.nativeElement.querySelector('app-sidebar')?.textContent).not.toContain('DESDE EXPEDIENTES');
    for (const text of ['Demandados por expediente', 'Actuaciones por expediente', 'Documentos por expediente'])
      expect(fixture.nativeElement.querySelector('app-sidebar')?.textContent).not.toContain(text);
    expect(fixture.nativeElement.querySelector('.mock-notice')).toBeNull();
  });
  it('los enlaces de módulos pendientes del menú abren el aviso sin inicializar mocks', async () => {
    const fixture = TestBed.createComponent(App),
      router = TestBed.inject(Router);
    await router.navigateByUrl('/panel-control');
    await fixture.whenStable();
    flushPanelRequests(TestBed.inject(HttpTestingController));
    await fixture.whenStable();
    const targets = [
      '/usuarios',
    ];
    for (const target of targets) {
      const link: HTMLAnchorElement = fixture.nativeElement.querySelector(
        'app-sidebar a[href="' + target + '"]',
      );
      expect(link).toBeTruthy();
      link.click();
      await fixture.whenStable();
      expect(router.url).toBe(target);
      expect(fixture.nativeElement.querySelector('app-sidebar a[href="/usuarios"]')?.textContent?.trim()).toBe('Usuarios y roles');
      const http = TestBed.inject(HttpTestingController);
      http.match('/api/usuarios').forEach((request) => request.flush([]));
      http.match('/api/roles').forEach((request) => request.flush([]));
      http.match('/api/sucursales').forEach((request) => request.flush([]));
    }
  });
  it('el menú conserva la visibilidad por rol y no ofrece registros concretos', async () => {
    const fixture = TestBed.createComponent(App),
      session = TestBed.inject(TestSession);
    await TestBed.inject(Router).navigateByUrl('/panel-control');
    await fixture.whenStable();
    flushPanelRequests(TestBed.inject(HttpTestingController));
    await fixture.whenStable();
    for (const rol of readers) {
      session.profile.set({ ...session.profile(), rol, sucursalId: rol === 'Admin' ? null : 1 });
      fixture.detectChanges();
      const sidebar: HTMLElement = fixture.nativeElement.querySelector('app-sidebar');
      expect(!!sidebar.querySelector('a[href="/usuarios"]'), rol).toBe(rol === 'Admin');
      expect(!!sidebar.querySelector('a[href="/auditoria"]'), rol).toBe(rol === 'Admin');
      expect(sidebar.querySelectorAll('a[href="/casos"]').length).toBe(1);
      expect(
        [...sidebar.querySelectorAll('a')].some((a) => /\/\d+/.test(a.getAttribute('href') ?? '')),
      ).toBe(false);
    }
  });
  it('conserva la consulta HTTP real al salir del aviso hacia expedientes', async () => {
    const h = await RouterTestingHarness.create();
    await h.navigateByUrl('/roles/1/editar');
    await h.navigateByUrl('/casos', CaseSummary);
    const http = TestBed.inject(HttpTestingController);
    http.expectOne((r) => r.url === '/api/casos/pagina').flush({
      total: 1, pagina: 1, hayRegistros: true,
      filas: [{ caso: registrationFixture.caso, etiquetas: {}, estadoFinal: false,
        demandados: registrationFixture.demandados[0].nombre, demandadosResumen: registrationFixture.demandados[0].nombre }],
    });
    h.detectChanges();
    expect(h.routeNativeElement?.querySelector('a[href="/casos/registrados/80"]')).toBeTruthy();
  });
});
