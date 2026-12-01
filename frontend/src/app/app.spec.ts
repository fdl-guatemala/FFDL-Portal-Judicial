import { TestBed } from '@angular/core/testing';
import { Router, provideRouter } from '@angular/router';
import { App } from './app';
import { routes } from './app.routes';
import { MockStore } from './core/services/mock-store';
import { Session } from './core/services/session';
import { TestSession } from './core/services/session.testing';
import { Registro } from './features/casos/registro/registro';
import { RegistroCatalogos } from './core/services/registro-catalogos';
import {
  catalogueFixture,
  fillRegistration,
  registrationFixture,
} from './features/casos/registro/registro.testing';
import { of } from 'rxjs';
import { FichaApi } from './core/services/ficha-api';
import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { RouterTestingHarness } from '@angular/router/testing';
import { CaseDetail } from './features/casos/case-detail';
import { CaseSummary } from './features/casos/case-summary';
import { DefendantDetail } from './features/demandados/defendant-detail';
import { CasosConsultaApi } from './core/services/casos-consulta-api';
import { ActuacionesApi } from './core/services/actuaciones-api';
import { AuditoriaApi } from './core/services/auditoria-api';

describe('Navegación del prototipo', () => {
  beforeEach(() =>
    TestBed.configureTestingModule({
      providers: [
        provideRouter(routes),
        {
          provide: FichaApi,
          useFactory: () => Object.assign(new FichaApi(), {
            caso: (id: number) => of({ ...registrationFixture.caso, id }),
            demandado: (id: number) => of({ ...registrationFixture.demandados[0], id, casoId: 1 }),
            demandados: (casoId: number) =>
              of([{ ...registrationFixture.demandados[0], id: 1, casoId }]),
            grupo: () => of(null),
            grupos: () => of([]),
            actuaciones: (casoId: number) =>
              of([
                {
                  id: 2,
                  casoId,
                  demandadoId: 1,
                  fecha: '2026-11-04',
                  descripcion: 'Notificación individual',
                  usuarioId: 1,
                  version: 0,
                },
                {
                  id: 1,
                  casoId,
                  demandadoId: null,
                  fecha: '2026-11-03',
                  descripcion: 'Presentación general',
                  usuarioId: 1,
                  version: 0,
                },
              ]),
            documentos: (casoId: number) =>
              of([
                {
                  id: 1,
                  casoId,
                  demandadoId: null,
                  nombre: 'Documento de prueba.pdf',
                  tipo: 'PDF',
                  tamanoBytes: 120,
                  subidoPor: 1,
                  subidoEn: null,
                  version: 0,
                },
              ]),
          }),
        },
        { provide: Session, useExisting: TestSession },
        {
          provide: ActuacionesApi,
          useValue: {
            listar: () => of([]),
            pagina: () => of({ filas: [], pagina: 1, total: 0, hayRegistros: false }),
            obtener: (id: number) =>
              of({
                id,
                casoId: 1,
                demandadoId: null,
                fecha: '2026-11-05',
                descripcion: 'Actuación de prueba',
                usuarioId: 1,
                version: 0,
              }),
          },
        },
        {
          provide: AuditoriaApi,
          useValue: {
              listar: () => of([]),
              obtener: (id: number) =>
                of({
                  id,
                  usuarioId: 1,
                  accion: 'CONSULTAR',
                  tabla: 'casos',
                  registroId: 1,
                  valorAnterior: null,
                  valorNuevo: null,
                  fecha: '2026-11-05T10:00:00',
                }),
          },
        },
        provideHttpClient(),
        provideHttpClientTesting(),
        { provide: RegistroCatalogos, useValue: { load: () => of(catalogueFixture) } },
        {
          provide: CasosConsultaApi,
          useValue: {
            listar: () =>
              of([1, 2].map((id) => ({ ...registrationFixture.caso, id, correlativo: id }))),
            filtros: () => of(catalogueFixture),
            pagina: ({ q, tamano, pagina }: { q: string; tamano: number; pagina: number }) => {
              const ids = q ? [1] : [1, 2];
              return of({
                total: ids.length, pagina, hayRegistros: true,
                filas: ids.slice((pagina - 1) * tamano, pagina * tamano).map((id) => ({
                  caso: { ...registrationFixture.caso, id, correlativo: id },
                  demandados: id === 1 ? 'Persona de ejemplo A' : '',
                  demandadosResumen: id === 1 ? 'Persona de ejemplo A' : '',
                  etiquetas: {}, estadoFinal: false,
                })),
              });
            },
          },
        },
      ],
    }),
  );
  it('navega del resumen al caso, ficha individual, historial y documentos', async () => {
    const harness = await RouterTestingHarness.create();
    const summary = await harness.navigateByUrl('/casos', CaseSummary);
    summary.query.set('Persona de ejemplo A');
    harness.detectChanges();
    expect(summary.rows().map((c) => c.id)).toEqual([1]);
    summary.query.set('');
    summary.size.set(1);
    harness.detectChanges();
    expect(summary.rows().length).toBe(1);
    summary.page.set(2);
    harness.detectChanges();
    expect(summary.rows()[0].id).toBe(2);
    await harness.navigateByUrl('/casos/1?tab=demandados', CaseDetail);
    const link = harness.routeNativeElement?.querySelector<HTMLAnchorElement>(
      'a[href="/demandados/1?casoId=1"]',
    );
    expect(link).toBeTruthy();
    const detail = await harness.navigateByUrl(link!.getAttribute('href')!, DefendantDetail);
    expect(detail.state().data?.actuaciones.data?.map((a) => a.id)).toEqual([2, 1]);
    expect(harness.routeNativeElement?.textContent).toContain('Todos los documentos');
    expect(harness.routeNativeElement?.querySelector('a[href="/documentos/1"]')).toBeNull();
    await harness.navigateByUrl('/documentos/1');
    expect(harness.routeNativeElement?.textContent).toContain('Funcionalidad en integración');
  }, 20000);
  it('mantiene la pestaña en la URL y diferencia actuaciones generales e individuales', async () => {
    const harness = await RouterTestingHarness.create();
    await harness.navigateByUrl('/casos/1?tab=actuaciones', CaseDetail);
    expect(harness.routeNativeElement?.querySelectorAll('.chronology article').length).toBe(2);
    expect(harness.routeNativeElement?.textContent).toContain('Del expediente');
    expect(harness.routeNativeElement?.textContent).toContain('Individual');
    expect(
      harness.routeNativeElement?.querySelector('.tabs [aria-current="page"]')?.textContent,
    ).toContain('Actuaciones');
    await harness.navigateByUrl('/casos/1?tab=documentos');
    expect(harness.routeNativeElement?.querySelector('#docs-title')?.textContent).toContain(
      'Documentos',
    );
    await harness.navigateByUrl('/casos/1?tab=demandados');
    expect(harness.routeNativeElement?.textContent).toContain('Saldo individual');
  });
  it('no ofrece auditoría simulada en las fichas reales', async () => {
    const harness = await RouterTestingHarness.create();
    const detail = await harness.navigateByUrl('/casos/1?tab=auditoria', CaseDetail);
    expect(detail.tabs().some((t) => t.key === 'auditoria')).toBe(false);
    expect(detail.active()).toBe('demandados');
    expect(harness.routeNativeElement?.querySelector('a[href*="tab=auditoria"]')).toBeNull();
  });
  it('muestra la navegación y el resumen en la aplicación', async () => {
    const fixture = TestBed.createComponent(App);
    await TestBed.inject(Router).navigateByUrl('/dashboard');
    await fixture.whenStable();
    expect((fixture.nativeElement as HTMLElement).querySelector('h1')?.textContent).toContain(
      'Resumen de expedientes',
    );
    const page = fixture.nativeElement as HTMLElement;
    expect(page.querySelector('app-case-summary table')).toBeTruthy();
    expect(page.querySelector('main .metrics')).toBeNull();
    expect(page.querySelector('main')?.textContent).not.toContain('Accesos rápidos');
    expect([...page.querySelectorAll('thead th')].map((th) => th.textContent?.trim())).toEqual([
      'Caso',
      'Asistencia financiera',
      'Demandados',
      'Sucursal',
      'Expediente',
      'Estado',
      'Última gestión',
    ]);
    expect(page.querySelector('.mock-notice')).toBeNull();
    expect(page.querySelector('nav a[href="/dashboard"]')?.textContent).toContain('Resumen');
  });
  it('permite abrir listados, formularios y detalles de todas las funcionalidades', async () => {
    const harness = await RouterTestingHarness.create();
    for (const feature of [
      'casos',
      'demandados',
      'actuaciones',
      'documentos',
      'usuarios',
      'roles',
      'sucursales',
      'grupos',
      'estados',
      'oficiales',
      'tipos-juicio',
      'tipos-garantia',
    ]) {
      for (const suffix of ['', '/nuevo', '/1', '/1/editar']) {
        await harness.navigateByUrl('/' + feature + suffix);
        expect(harness.routeNativeElement?.querySelector('h1')).toBeTruthy();
      }
    }
    for (const url of [
      '/login',
      '/dashboard',
      '/panel-control',
      '/auditoria',
      '/auditoria/1',
      '/acceso-denegado',
      '/ruta-inexistente',
    ]) {
      await harness.navigateByUrl(url);
      if (url === '/panel-control') {
        const http = TestBed.inject(HttpTestingController);
        http.expectOne('/api/casos').flush([]);
        http.expectOne('/api/demandados').flush([]);
        http.expectOne('/api/actuaciones').flush([]);
        http.expectOne('/api/documentos').flush([]);
        http.match('/api/sucursales').filter((request) => !request.cancelled).forEach((request) => request.flush([]));
        await harness.fixture.whenStable();
      }
      expect(harness.routeNativeElement?.querySelector('h1')).toBeTruthy();
    }
  }, 20000);
  it('rechaza formularios incompletos y registra un expediente completo sin modificar mocks', async () => {
    const harness = await RouterTestingHarness.create();
    const form = await harness.navigateByUrl('/casos/nuevo', Registro);
    form.requestReview();
    expect(form.form.invalid).toBe(true);
    expect(form.error()).toContain('Revise');
    fillRegistration(form);
    harness.detectChanges();
    const http = TestBed.inject(HttpTestingController);
    http.match('/api/sucursales/1/correlativo/siguiente').forEach((request) => request.flush({ siguiente: 10 }));
    expect(form.form.valid).toBe(true);
    form.requestReview();
    form.save();
    http.expectOne('/api/casos/registro-completo').flush(registrationFixture);
    http.verify();
    await harness.fixture.whenStable();
    expect(
      TestBed.inject(MockStore)
        .list('casos')
        .some((c) => c['noExpediente'] === 'REAL-10'),
    ).toBe(false);
    expect(form.result()?.caso.id).toBe(80);
  });
  it('dirige a acceso denegado al abrir administración con un perfil de sucursal', async () => {
    TestBed.inject(TestSession).select(3);
    const harness = await RouterTestingHarness.create();
    await harness.navigateByUrl('/usuarios');
    expect(TestBed.inject(Router).url).toBe('/acceso-denegado');
  });
});
