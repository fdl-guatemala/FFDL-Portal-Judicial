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
import { CasosConsultaApi } from '../../core/services/casos-consulta-api';
import { CaseSummary } from '../casos/case-summary';
import { catalogueFixture, registrationFixture } from '../casos/registro/registro.testing';

const modules = [
  'documentos',
  'grupos',
  'usuarios',
  'roles',
  'sucursales',
  'oficiales',
  'estados',
  'tipos-juicio',
  'tipos-garantia',
];
const pendingUrls = [
  '/actuaciones/nuevo',
  '/actuaciones/2147483647/editar',
  ...modules.flatMap((module) =>
    ['', '/nuevo', '/2147483647', '/2147483647/editar'].map((suffix) => '/' + module + suffix),
  ),
  '/demandados',
  '/demandados/nuevo',
  '/auditoria',
  '/auditoria/2147483647',
  '/panel-control',
];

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
        { provide: RegistroCatalogos, useValue: { load: () => of(catalogueFixture) } },
      ],
    }),
  );
  afterEach(() => {
    TestBed.inject(HttpTestingController).verify();
    TestBed.resetTestingModule();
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
          const catalogue = [
            'roles',
            'sucursales',
            'oficiales',
            'estados',
            'tipos-juicio',
            'tipos-garantia',
          ].includes(module);
          const editor = !['Gerencia general', 'Auditoria'].includes(rol);
          const allowed =
            rol === 'Admin' ||
            (!adminOnly &&
              (!writing ||
                (!catalogue && editor && !(module === 'grupos' && url.endsWith('/nuevo')))));
          await h.navigateByUrl(url);
          expect(TestBed.inject(Router).url, url).toBe(allowed ? url : '/acceso-denegado');
          if (allowed) {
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
    for (const url of ['/panel-control', '/actuaciones', '/documentos', '/demandados', '/grupos']) {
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
    await h.navigateByUrl('/actuaciones/1/editar');
    expect(h.routeNativeElement?.querySelector('h1')?.textContent).toBe('Actuaciones');
    await h.navigateByUrl('/documentos/2');
    expect(h.routeNativeElement?.querySelector('h1')?.textContent).toBe('Documentos');
    expect(h.routeNativeElement?.querySelectorAll('a[href*="/2"]')).toHaveLength(0);
  });
  it('el panel no muestra cantidades y sus accesos rápidos conducen a operaciones reales', async () => {
    const h = await RouterTestingHarness.create();
    await h.navigateByUrl('/panel-control');
    expect(h.routeNativeElement?.textContent).toContain(
      'Los indicadores del panel aún no están disponibles',
    );
    expect(h.routeNativeElement?.querySelector('dl,table,.metrics')).toBeNull();
    expect(h.routeNativeElement?.querySelector('a[href="/actuaciones/nuevo"]')).toBeNull();
    expect(h.routeNativeElement?.querySelector('a[href="/casos"]')).toBeTruthy();
    TestBed.inject(HttpTestingController).expectNone(() => true);
  });

  it('los enlaces del menú hacia demandados, actuaciones y documentos seleccionan un caso real', async () => {
    TestBed.overrideProvider(CasosConsultaApi, {
      useValue: {
        load: () =>
          of({
            casos: [registrationFixture.caso],
            demandados: registrationFixture.demandados,
            grupos: [],
            catalogos: catalogueFixture,
          }),
      },
    });
    const fixture = TestBed.createComponent(App),
      router = TestBed.inject(Router);
    await router.navigateByUrl('/panel-control');
    await fixture.whenStable();
    for (const label of [
      'Demandados por expediente',
      'Actuaciones por expediente',
      'Documentos por expediente',
    ]) {
      const link = [
        ...(fixture.nativeElement.querySelectorAll(
          'app-sidebar a',
        ) as NodeListOf<HTMLAnchorElement>),
      ].find((a) => a.textContent?.trim() === label)!;
      expect(link.getAttribute('href')).toBe('/casos');
      link.click();
      await fixture.whenStable();
      expect(router.url).toBe('/casos');
      expect(fixture.nativeElement.querySelector('app-case-summary table')).toBeTruthy();
    }
    expect(
      fixture.nativeElement.querySelector('app-sidebar a[href="/actuaciones/nuevo"]'),
    ).toBeNull();
    expect(fixture.nativeElement.querySelector('.mock-notice')).toBeNull();
  });
  it('los enlaces de módulos pendientes del menú abren el aviso sin inicializar mocks', async () => {
    const fixture = TestBed.createComponent(App),
      router = TestBed.inject(Router);
    await router.navigateByUrl('/panel-control');
    await fixture.whenStable();
    const targets = [
      '/panel-control',
      '/grupos',
      '/usuarios',
      '/roles',
      '/sucursales',
      '/estados',
      '/oficiales',
      '/tipos-juicio',
      '/tipos-garantia',
      '/auditoria',
    ];
    for (const target of targets) {
      const link: HTMLAnchorElement = fixture.nativeElement.querySelector(
        'app-sidebar a[href="' + target + '"]',
      );
      expect(link).toBeTruthy();
      link.click();
      await fixture.whenStable();
      expect(router.url).toBe(target);
      expect(fixture.nativeElement.querySelector('#integration-title')?.textContent).toBe(
        'Funcionalidad en integración',
      );
    }
  });
  it('el menú conserva la visibilidad por rol y no ofrece registros concretos', async () => {
    const fixture = TestBed.createComponent(App),
      session = TestBed.inject(TestSession);
    await TestBed.inject(Router).navigateByUrl('/panel-control');
    await fixture.whenStable();
    for (const rol of readers) {
      session.profile.set({ ...session.profile(), rol, sucursalId: rol === 'Admin' ? null : 1 });
      fixture.detectChanges();
      const sidebar: HTMLElement = fixture.nativeElement.querySelector('app-sidebar');
      expect(!!sidebar.querySelector('a[href="/usuarios"]'), rol).toBe(rol === 'Admin');
      expect(!!sidebar.querySelector('a[href="/auditoria"]'), rol).toBe(rol === 'Admin');
      expect(sidebar.querySelectorAll('a[href="/casos"]').length).toBe(4);
      expect(
        [...sidebar.querySelectorAll('a')].some((a) => /\/\d+/.test(a.getAttribute('href') ?? '')),
      ).toBe(false);
    }
  });
  it('conserva la consulta HTTP real al salir del aviso hacia expedientes', async () => {
    const h = await RouterTestingHarness.create();
    await h.navigateByUrl('/actuaciones/1/editar');
    await h.navigateByUrl('/casos', CaseSummary);
    const http = TestBed.inject(HttpTestingController);
    http.expectOne('/api/casos').flush([registrationFixture.caso]);
    http.expectOne('/api/demandados').flush(registrationFixture.demandados);
    h.detectChanges();
    expect(h.routeNativeElement?.querySelector('a[href="/casos/registrados/80"]')).toBeTruthy();
  });
});
