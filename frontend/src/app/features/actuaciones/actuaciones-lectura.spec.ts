import { provideHttpClient, withInterceptors } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { Router, provideRouter } from '@angular/router';
import { RouterTestingHarness } from '@angular/router/testing';
import { vi } from 'vitest';
import { routes } from '../../app.routes';
import { App } from '../../app';
import { Session } from '../../core/services/session';
import { TestSession } from '../../core/services/session.testing';
import { MockStore } from '../../core/services/mock-store';
import { apiErrorInterceptor } from '../../core/http/api-error';
import { credentialsInterceptor } from '../../core/http/credentials-interceptor';
import { sessionInterceptor } from '../../core/http/session-interceptor';
import { registrationFixture } from '../casos/registro/registro.testing';
import { ActuacionesList } from './actuaciones-list';
import { ActuacionDetail } from './actuacion-detail';
import { ActuacionLectura } from '../../core/models/actuaciones-api';

const caso = {
  ...registrationFixture.caso,
  id: 80,
  sucursalId: 1,
  correlativo: 126,
  noExpediente: 'JUD-126',
};
const otroCaso = { ...caso, id: 81, sucursalId: 2 };
const person = { ...registrationFixture.demandados[0], id: 90, casoId: 80, nombre: 'María López' };
const otraPersona = { ...person, id: 91, casoId: 81, nombre: 'Otra sucursal' };
const actuacion = (id = 30, demandadoId: number | null = null): ActuacionLectura => ({
  id,
  casoId: 80,
  demandadoId,
  fecha: '2026-11-05',
  descripcion: 'Presentación de memorial',
  usuarioId: 11,
  version: 4,
});

describe('Bloque 2, etapa 1: listado y detalle HTTP real (transporte simulado)', () => {
  let http: HttpTestingController;
  let router: Router;
  beforeEach(() => {
    TestBed.configureTestingModule({
      providers: [
        provideRouter(routes),
        provideHttpClient(withInterceptors([apiErrorInterceptor, credentialsInterceptor])),
        provideHttpClientTesting(),
        { provide: Session, useExisting: TestSession },
        {
          provide: MockStore,
          useFactory: () => {
            throw Error('No se permite MockStore en actuaciones');
          },
        },
      ],
    });
    http = TestBed.inject(HttpTestingController);
    router = TestBed.inject(Router);
  });
  afterEach(() => {
    http.verify();
    TestBed.resetTestingModule();
  });
  function flushReferences(cases = [caso], people = [person]) {
    const referencias = http.match((r) => r.url.startsWith('/api/actuaciones/referencias/'));
    for (const ref of referencias) {
      const elegida = Number(ref.request.params.get('elegida'));
      const items = ref.request.url.endsWith('/expedientes') ? cases : people;
      ref.flush({
        resultados: { filas: items, total: items.length, pagina: 1, hayRegistros: items.length > 0 },
        seleccionada: items.find((i) => i.id === elegida) ?? null,
      });
    }
  }
  function flushList(rows = [actuacion(), actuacion(31, 90)], cases = [caso], people = [person],
                     filtros: Record<string, string> = {}, hayRegistros = rows.length > 0) {
    const req = http.expectOne((r) => r.url === '/api/actuaciones/pagina');
    for (const [key, value] of Object.entries(filtros)) expect(req.request.params.get(key)).toBe(value);
    const get = (key: string) => req.request.params.get(key);
    const orden = get('orden') === 'fecha-asc' ? 1 : -1;
    const tamano = Number(get('tamano'));
    // Fixture de transporte. La semántica de los filtros y el aislamiento se prueban en PostgreSQL.
    const resultados = rows
      .filter((a) => (!get('casoId') || a.casoId === Number(get('casoId'))) &&
        (!get('demandadoId') || a.demandadoId === Number(get('demandadoId'))) &&
        (!get('alcance') || (get('alcance') === 'general') === (a.demandadoId === null)) &&
        (get('q') !== 'maria' || a.demandadoId === 90))
      .sort((a, b) => (a.fecha.localeCompare(b.fecha) || a.id - b.id) * orden);
    const pagina = Math.min(Number(get('pagina')), Math.max(1, Math.ceil(resultados.length / tamano)));
    req.flush({
      filas: resultados.slice((pagina - 1) * tamano, pagina * tamano).map((a) => ({
        actuacion: a, caso: cases.find((c) => c.id === a.casoId),
        demandado: people.find((d) => d.id === a.demandadoId) ?? null,
      })),
      total: resultados.length, pagina, hayRegistros,
    });
    flushReferences(cases, people);
  }
  async function list(url = '/actuaciones', rows = [actuacion(), actuacion(31, 90)]) {
    const harness = await RouterTestingHarness.create();
    const page = await harness.navigateByUrl(url, ActuacionesList);
    harness.detectChanges();
    if (!page.filterError()) flushList(rows, [caso], [person],
      Object.fromEntries([...new URL(url, 'http://example.test').searchParams].filter(([k]) => k !== 'page' && k !== 'size')));
    harness.detectChanges();
    return { harness, page };
  }
  async function detail(id = 30) {
    const harness = await RouterTestingHarness.create();
    const page = await harness.navigateByUrl('/actuaciones/' + id, ActuacionDetail);
    harness.detectChanges();
    return { harness, page };
  }

  it('lista generales e individuales con relaciones en bloque y sin resolver cada fila', async () => {
    const { harness, page } = await list();
    expect(page.rows().map((r) => r.actuacion.id)).toEqual([31, 30]);
    const el = harness.routeNativeElement!;
    expect(el.textContent).toContain('Expediente');
    expect(el.textContent).toContain('Individual');
    expect(el.textContent).toContain('María López');
    expect(el.querySelector('a[href="/casos/registrados/80"]')?.textContent?.trim()).toBe('126');
    expect(el.textContent).toContain('Sucursal 1');
    expect(el.querySelector('a[href="/actuaciones/31"]')).toBeTruthy();
    expect(el.querySelector('a[href="/actuaciones/nuevo"]')).toBeTruthy();
    expect(el.querySelector('a[href="/actuaciones/31/editar"]')).toBeTruthy();
    http.expectNone((r) => /\/api\/(casos|demandados)\//.test(r.url));
  });
  it('presenta el historial según Figma sin modificar fechas ISO ni inventar autores', async () => {
    const { harness, page } = await list();
    const root = harness.routeNativeElement!;
    expect(root.querySelector('h1')?.textContent).toBe('Actuaciones judiciales');
    expect(root.textContent).toContain('Portal judicial / Actuaciones');
    expect(root.querySelector('h2')?.textContent).toBe('Historial registrado');
    expect([...root.querySelectorAll('thead th')].map((th) => th.textContent?.trim())).toEqual([
      'Fecha',
      'Vínculo',
      'Expediente',
      'Demandado',
      'Descripción',
      'Registrado por',
      'Acciones',
    ]);
    expect(root.querySelector('time')?.textContent?.trim()).toBe('05/11/2026');
    expect(root.querySelector('time')?.getAttribute('datetime')).toBe('2026-11-05');
    expect(page.rows()[0].actuacion.fecha).toBe('2026-11-05');
    expect(root.querySelector('tbody tr td:nth-child(6)')?.textContent?.trim()).toBe(
      'Usuario ID 11',
    );
    expect(root.textContent).toContain('Todo el expediente');
    expect(root.querySelector('nav[aria-label="Paginación de actuaciones"]')).toBeTruthy();
    expect(root.querySelector('input[type="search"]')?.getAttribute('placeholder')).toBe(
      'Expediente, demandado o descripción…',
    );
    http.expectNone(() => true);
  });
  it('carga referencias al desplegar filtros y conserva la URL', async () => {
    const { harness } = await list('/actuaciones?casoId=80&orden=fecha-asc');
    const root = harness.routeNativeElement!;
    const panel = root.querySelector<HTMLElement>('#actuation-advanced-filters')!;
    const toggle = root.querySelector<HTMLButtonElement>('.more-toggle')!;
    expect(panel.hidden).toBe(true);
    toggle.click();
    harness.detectChanges();
    flushReferences();
    harness.detectChanges();
    expect(panel.hidden).toBe(false);
    expect(toggle.getAttribute('aria-expanded')).toBe('true');
    expect(root.querySelector<HTMLSelectElement>('.secondary-filters select')!.value).toBe('80');
    toggle.click();
    harness.detectChanges();
    flushReferences();
    expect(panel.hidden).toBe(true);
    expect(router.url).toBe('/actuaciones?casoId=80&orden=fecha-asc');
    http.expectNone(() => true);
  });
  it('pagina las referencias sin cambiar los filtros ni descargar todos los expedientes', async () => {
    const { harness, page } = await list('/actuaciones?q=memorial');
    page.moreFilters.set(true);
    harness.detectChanges();
    const inicial = http.expectOne((r) => r.url.endsWith('/referencias/expedientes'));
    expect(inicial.request.params.get('pagina')).toBe('1');
    expect(inicial.request.params.get('q')).toBe('memorial');
    inicial.flush({ resultados: { filas: [caso], total: 51, pagina: 1, hayRegistros: true }, seleccionada: null });
    flushReferences();
    harness.detectChanges();
    const select = harness.routeNativeElement!.querySelector<HTMLSelectElement>('.secondary-filters select')!;
    select.value = 'siguiente';
    select.dispatchEvent(new Event('change'));
    harness.detectChanges();
    const segunda = http.expectOne((r) => r.url.endsWith('/referencias/expedientes'));
    expect(segunda.request.params.get('pagina')).toBe('2');
    segunda.flush({ resultados: { filas: [otroCaso], total: 51, pagina: 2, hayRegistros: true }, seleccionada: null });
    harness.detectChanges();
    expect(select.querySelector('option[value="81"]')).toBeTruthy();
    expect(select.querySelector('option[value="anterior"]')).toBeTruthy();
    select.value = 'alternar-busqueda';
    select.dispatchEvent(new Event('change'));
    harness.detectChanges();
    const catalogo = http.expectOne((r) => r.url.endsWith('/referencias/expedientes'));
    expect(catalogo.request.params.get('q')).toBe('');
    expect(catalogo.request.params.get('pagina')).toBe('1');
    catalogo.flush({ resultados: { filas: [caso], total: 1, pagina: 1, hayRegistros: true }, seleccionada: null });
    flushReferences();
    expect(router.url).toBe('/actuaciones?q=memorial');
    http.expectNone((r) => r.url === '/api/casos' || r.url === '/api/demandados' || r.url.endsWith('/pagina'));
  });
  it('conserva descripciones extensas, saltos de línea e identificadores largos sin alterar enlaces', async () => {
    const description = 'Descripción extensa de una actuación judicial. '.repeat(30) + '\nSegunda línea.';
    const identifier = 'JUD-IDENTIFICADOR-EXTENSO-2026-0000000000000000001';
    const harness = await RouterTestingHarness.create();
    const page = await harness.navigateByUrl('/actuaciones', ActuacionesList);
    flushList([{ ...actuacion(), descripcion: description }], [{ ...caso, noExpediente: identifier }]);
    await harness.fixture.whenStable();
    harness.detectChanges();
    const root = harness.routeNativeElement!;
    expect(root.querySelector('td.description')?.textContent).toBe(description);
    expect(root.textContent).toContain(identifier);
    expect(root.querySelector('time')?.getAttribute('datetime')).toBe('2026-11-05');
    expect(root.querySelector('.scope-badge')?.textContent?.trim()).toBe('Expediente');
    expect(page.rows()[0].actuacion.descripcion).toBe(description);
    expect([...root.querySelectorAll<HTMLAnchorElement>('tbody a')].map((link) => link.pathname))
      .toEqual(['/casos/registrados/80', '/actuaciones/30', '/actuaciones/30/editar']);
    http.expectNone(() => true);
  });
  it('usa enlaces independientes para expediente, consulta y edición conservando el retorno', async () => {
    const { harness } = await list('/actuaciones?q=memorial&size=25&page=1');
    const row = harness.routeNativeElement!.querySelector('.actuation-row')!;
    const links = [...row.querySelectorAll<HTMLAnchorElement>('a')];
    expect(links.map((a) => a.pathname)).toEqual([
      '/casos/registrados/80',
      '/actuaciones/31',
      '/actuaciones/31/editar',
    ]);
    expect(links[0].classList.contains('case-link')).toBe(true);
    expect(links[1].search).toContain('q=memorial');
    expect(links[2].search).toContain('size=25');
    expect(row.querySelector('a a, a button, button a')).toBeNull();
    for (const link of links) {
      const navigate = vi.spyOn(router, 'navigateByUrl').mockResolvedValue(true);
      link.click();
      expect(navigate).toHaveBeenCalledOnce();
      expect(String(navigate.mock.calls[0][0])).toContain(link.pathname);
      navigate.mockRestore();
    }
    http.expectNone(() => true);
  });
  it('la búsqueda visual y limpiar filtros conservan el filtrado inmediato en URL', async () => {
    const { harness, page } = await list();
    const input =
      harness.routeNativeElement!.querySelector<HTMLInputElement>('input[type="search"]')!;
    input.value = 'maria';
    input.dispatchEvent(new Event('input'));
    await harness.fixture.whenStable();
    harness.detectChanges();
    flushList(undefined, undefined, undefined, { q: 'maria', pagina: '1' });
    harness.detectChanges();
    expect(page.rows().map((row) => row.actuacion.id)).toEqual([31]);
    expect(router.parseUrl(router.url).queryParams['q']).toBe('maria');
    const clear = [
      ...harness.routeNativeElement!.querySelectorAll<HTMLButtonElement>('button'),
    ].find((b) => b.textContent?.includes('Limpiar filtros'))!;
    clear.click();
    await harness.fixture.whenStable();
    harness.detectChanges();
    flushList();
    harness.detectChanges();
    expect(router.url).toBe('/actuaciones');
    expect(page.rows().length).toBe(2);
    http.expectNone(() => true);
  });
  it('la navegación de filtros conserva el foco aunque App enfoque el título al navegar', async () => {
    const fixture = TestBed.createComponent(App);
    await router.navigateByUrl('/actuaciones');
    fixture.detectChanges();
    flushList();
    fixture.detectChanges();
    await fixture.whenStable();
    const input = (fixture.nativeElement as HTMLElement).querySelector<HTMLInputElement>(
      'input[type="search"]',
    )!;
    input.focus();
    input.value = 'maria';
    input.dispatchEvent(new Event('input'));
    await fixture.whenStable();
    await new Promise((resolve) => setTimeout(resolve, 0));
    fixture.detectChanges();
    flushList(undefined, undefined, undefined, { q: 'maria' });
    expect(router.parseUrl(router.url).queryParams['q']).toBe('maria');
    expect(document.activeElement).toBe(input);
    http.expectNone(() => true);
  });
  it('muestra carga y diferencia vacío real de filtro sin coincidencias', async () => {
    const harness = await RouterTestingHarness.create();
    const page = await harness.navigateByUrl('/actuaciones', ActuacionesList);
    harness.detectChanges();
    expect(page.state().loading).toBe(true);
    flushList([]);
    harness.detectChanges();
    expect(harness.routeNativeElement?.textContent).toContain('No hay actuaciones registradas');
    page.retry.next();
    harness.detectChanges();
    flushList();
    harness.detectChanges();
    await router.navigateByUrl('/actuaciones?q=sin-coincidencias');
    harness.detectChanges();
    flushList([], undefined, undefined, { q: 'sin-coincidencias' }, true);
    harness.detectChanges();
    expect(harness.routeNativeElement?.textContent).toContain(
      'No hay actuaciones para los filtros',
    );
  });
  it('distingue expedientes con el mismo correlativo en sucursales diferentes', async () => {
    const h = await RouterTestingHarness.create();
    const page = await h.navigateByUrl('/actuaciones', ActuacionesList);
    flushList(
      [actuacion(), { ...actuacion(32, 91), casoId: 81 }],
      [caso, otroCaso],
      [person, otraPersona],
    );
    h.detectChanges();
    expect(page.rows().map((row) => row.caso.id)).toEqual([81, 80]);
    expect(h.routeNativeElement?.querySelector('a[href="/casos/registrados/80"]')).toBeTruthy();
    expect(h.routeNativeElement?.querySelector('a[href="/casos/registrados/81"]')).toBeTruthy();
    await router.navigateByUrl('/actuaciones?casoId=81');
    h.detectChanges();
    flushList([{ ...actuacion(32, 91), casoId: 81 }], [caso, otroCaso], [person, otraPersona], { casoId: '81' });
    h.detectChanges();
    expect(page.rows().map((row) => row.actuacion.id)).toEqual([32]);
    http.expectNone(() => true);
  });
  for (const q of ['memorial', 'MEMORIAL', 'maria', 'JUD-126']) {
    it('busca sin depender de mayúsculas ni acentos: ' + q, async () => {
      const { page } = await list('/actuaciones?q=' + q);
      expect(page.state().data?.total).toBe(q === 'maria' ? 1 : 2);
      http.expectNone(() => true);
    });
  }
  it('conserva filtros de URL, aplica fechas inclusivas y filtra demandado sin incluir generales', async () => {
    const url =
      '/actuaciones?casoId=80&demandadoId=90&alcance=individual&desde=2026-11-05&hasta=2026-11-05&orden=fecha-asc';
    const { harness, page } = await list(url);
    expect(router.url).toBe(url);
    expect(page.rows().map((r) => r.actuacion.id)).toEqual([31]);
    const href = harness.routeNativeElement
      ?.querySelector<HTMLAnchorElement>('a[aria-label="Ver actuación 31"]')
      ?.getAttribute('href');
    expect(router.parseUrl(href!).queryParams).toEqual(router.parseUrl(url).queryParams);
    await harness.navigateByUrl(href!, ActuacionDetail);
    http.expectOne('/api/actuaciones/31').flush(actuacion(31, 90));
    http.expectOne('/api/casos/80').flush(caso);
    http.expectOne('/api/demandados/90').flush(person);
    harness.detectChanges();
    expect(
      harness.routeNativeElement?.querySelector('a[href^="/actuaciones?"]')?.getAttribute('href'),
    ).toBe(url);
  });
  it('filtra solo generales y solicita la primera página al cambiar filtros', async () => {
    const { harness, page } = await list('/actuaciones?alcance=general&page=3');
    expect(page.rows().map((r) => r.actuacion.id)).toEqual([30]);
    page.setFilter('casoId', 80);
    await harness.fixture.whenStable();
    harness.detectChanges();
    flushList(undefined, undefined, undefined, { casoId: '80', alcance: 'general', pagina: '1' });
    expect(router.parseUrl(router.url).queryParams['page']).toBeUndefined();
    expect(router.parseUrl(router.url).queryParams['casoId']).toBe('80');
    http.expectNone(() => true);
  });
  it('ordena por fecha con desempate estable por ID y pagina con límites seguros', async () => {
    const rows = Array.from({ length: 27 }, (_, i) => ({
      ...actuacion(i + 1),
      fecha: i === 26 ? '2026-01-01' : '2026-11-05',
    }));
    const { harness, page } = await list('/actuaciones?page=2&size=10', rows);
    expect(page.rows().map((r) => r.actuacion.id)).toEqual([16, 15, 14, 13, 12, 11, 10, 9, 8, 7]);
    await router.navigateByUrl('/actuaciones?orden=fecha-asc&size=25&page=1');
    harness.detectChanges();
    flushList(rows, undefined, undefined, { orden: 'fecha-asc', tamano: '25', pagina: '1' });
    harness.detectChanges();
    expect(page.rows()[0].actuacion.id).toBe(27);
    expect(page.rows()[1].actuacion.id).toBe(1);
    expect(page.rows().length).toBe(25);
    await router.navigateByUrl('/actuaciones?page=999&size=10');
    harness.detectChanges();
    flushList(rows, undefined, undefined, { pagina: '999', tamano: '10' });
    harness.detectChanges();
    expect(page.page()).toBe(3);
    expect(page.rows().length).toBe(7);
    http.expectNone(() => true);
  });
  it('cambiar tamaño desde otra página conserva ambos valores en la URL', async () => {
    const rows = Array.from({ length: 27 }, (_, i) => actuacion(i + 1));
    const { harness, page } = await list('/actuaciones?page=2&size=10', rows);
    const select =
      harness.routeNativeElement!.querySelector<HTMLSelectElement>('app-pagination select')!;
    select.value = '25';
    select.dispatchEvent(new Event('change'));
    await harness.fixture.whenStable();
    harness.detectChanges();
    flushList(rows, undefined, undefined, { tamano: '25', pagina: '1' });
    harness.detectChanges();
    expect(page.size()).toBe(25);
    expect(page.page()).toBe(1);
    expect(page.rows().length).toBe(25);
    expect(router.parseUrl(router.url).queryParams['size']).toBe('25');
    http.expectNone(() => true);
  });
  for (const params of [
    'casoId=-1',
    'demandadoId=x',
    'desde=2026-02-30',
    'desde=2026-11-06&hasta=2026-11-05',
    'alcance=grupo',
    'orden=otro',
  ]) {
    it('informa filtros inválidos sin afirmar un listado vacío: ' + params, async () => {
      const { harness, page } = await list('/actuaciones?' + params);
      expect(page.filterError()).not.toBe('');
      expect(harness.routeNativeElement?.querySelector('table')).toBeNull();
      expect(harness.routeNativeElement?.querySelector('[role="alert"]')).toBeTruthy();
    });
  }
  for (const status of [0, 400, 401, 403, 404, 500]) {
    it('listado HTTP ' + status + ' no se convierte en una lista vacía', async () => {
      const harness = await RouterTestingHarness.create();
      const page = await harness.navigateByUrl('/actuaciones', ActuacionesList);
      const request = http.expectOne((r) => r.url === '/api/actuaciones/pagina');
      if (status === 0) request.error(new ProgressEvent('error'));
      else request.flush({}, { status, statusText: 'Error' });
      harness.detectChanges();
      expect(page.state().error).not.toBe('');
      expect(page.state().data).toBeNull();
      expect(harness.routeNativeElement?.querySelector('table')).toBeNull();
      expect(harness.routeNativeElement?.textContent).not.toContain('0 actuaciones encontradas');
      http.expectNone((r) => r.url === '/api/casos' || r.url === '/api/demandados');
    });
  }
  it('un fallo en las relaciones se informa y se puede reintentar', async () => {
    const harness = await RouterTestingHarness.create();
    const page = await harness.navigateByUrl('/actuaciones', ActuacionesList);
    http.expectOne((r) => r.url === '/api/actuaciones/pagina').flush({
      filas: [{ actuacion: actuacion(31, 90), caso, demandado: { ...person, casoId: 81 } }],
      total: 1, pagina: 1, hayRegistros: true,
    });
    harness.detectChanges();
    expect(page.state().data).toBeNull();
    expect(page.state().error).not.toBe('');
    page.retry.next();
    harness.detectChanges();
    flushList();
    harness.detectChanges();
    expect(page.state().data?.filas.length).toBe(2);
  });
  for (const rol of [
    'Admin',
    'Asistente',
    'Asesor legal',
    'Gerente de sucursal',
    'Jefe de operaciones',
    'Gerencia general',
    'Auditoria',
  ]) {
    it('permite consulta al rol ' + rol + ' y respeta su alcance', async () => {
      const session = TestBed.inject(TestSession);
      session.profile.set({ ...session.profile(), rol, sucursalId: rol === 'Admin' ? null : 1 });
      const global = ['Admin', 'Gerencia general', 'Auditoria', 'Jefe de operaciones'].includes(
        rol,
      );
      const harness = await RouterTestingHarness.create();
      const page = await harness.navigateByUrl('/actuaciones', ActuacionesList);
      const other = { ...actuacion(32, 91), casoId: 81 };
      flushList(
        global ? [actuacion(), other] : [actuacion()],
        global ? [caso, otroCaso] : [caso],
        global ? [person, otraPersona] : [person],
      );
      harness.detectChanges();
      expect(page.rows().length).toBe(global ? 2 : 1);
      expect(
        !!harness.routeNativeElement?.querySelector(
          'a[href$="/editar"],a[href="/actuaciones/nuevo"]',
        ),
      ).toBe(['Admin', 'Asistente', 'Asesor legal'].includes(rol));
    });
  }
  it('operativo sin sucursal no realiza consultas', async () => {
    const session = TestBed.inject(TestSession);
    session.profile.set({ ...session.profile(), rol: 'Asistente', sucursalId: null });
    const h = await RouterTestingHarness.create();
    await h.navigateByUrl('/actuaciones');
    expect(router.url).toBe('/acceso-denegado');
    http.expectNone(() => true);
  });
  it('no publica relaciones de otra sucursal aunque una respuesta las incluya', async () => {
    const session = TestBed.inject(TestSession);
    session.profile.set({ ...session.profile(), rol: 'Asistente', sucursalId: 1 });
    const { harness, page } = await list('/actuaciones', [{ ...actuacion(32, 91), casoId: 81 }]);
    expect(page.state().error).not.toBe('');
    expect(harness.routeNativeElement?.textContent).not.toContain('Otra sucursal');
  });
  it('detalle general carga solo actuación y expediente', async () => {
    const { harness, page } = await detail();
    http.expectOne('/api/actuaciones/30').flush(actuacion());
    http.expectOne('/api/casos/80').flush(caso);
    harness.detectChanges();
    expect(page.state().data?.demandado).toBeNull();
    expect(harness.routeNativeElement?.textContent).toContain('Del expediente');
    expect(
      harness.routeNativeElement?.querySelector('a[href="/casos/registrados/80?tab=actuaciones"]'),
    ).toBeTruthy();
    http.expectNone('/api/demandados');
  });
  it('detalle individual presenta y enlaza al demandado real', async () => {
    const { harness, page } = await detail();
    http.expectOne('/api/actuaciones/30').flush(actuacion(30, 90));
    http.expectOne('/api/casos/80').flush(caso);
    http.expectOne('/api/demandados/90').flush(person);
    harness.detectChanges();
    expect(page.state().data?.demandado?.nombre).toBe('María López');
    expect(
      harness.routeNativeElement?.querySelector('a[href="/demandados/90?casoId=80"]'),
    ).toBeTruthy();
  });
  it('detalle rechaza asociaciones incompatibles', async () => {
    const { page, harness } = await detail();
    http.expectOne('/api/actuaciones/30').flush(actuacion(30, 90));
    http.expectOne('/api/casos/80').flush(caso);
    http.expectOne('/api/demandados/90').flush({ ...person, casoId: 81 });
    harness.detectChanges();
    expect(page.state().data).toBeNull();
    expect(page.state().error).toContain('relaciones');
  });
  for (const status of [403, 404, 500]) {
    it('detalle conserva error HTTP ' + status, async () => {
      const { harness, page } = await detail();
      http.expectOne('/api/actuaciones/30').flush({}, { status, statusText: 'Error' });
      harness.detectChanges();
      expect(page.state().data).toBeNull();
      expect(page.state().error).not.toBe('');
    });
  }
  it('rechaza ID inválido antes del GET', async () => {
    const harness = await RouterTestingHarness.create();
    const page = await harness.navigateByUrl('/actuaciones/2147483648', ActuacionDetail);
    expect(page.state().error).toContain('inválido');
    http.expectNone(() => true);
  });
  it('cambiar ID cancela la lectura anterior y no muestra respuestas antiguas', async () => {
    const { harness, page } = await detail();
    const old = http.expectOne('/api/actuaciones/30');
    await harness.navigateByUrl('/actuaciones/31', ActuacionDetail);
    expect(old.cancelled).toBe(true);
    http.expectOne('/api/actuaciones/31').flush(actuacion(31));
    http.expectOne('/api/casos/80').flush(caso);
    harness.detectChanges();
    expect(page.state().data?.actuacion.id).toBe(31);
  });
  it('cambiar identidad oculta datos anteriores antes de aceptar la nueva lectura', async () => {
    const { harness, page } = await list();
    const session = TestBed.inject(TestSession);
    session.profile.set({ ...session.profile(), id: 99, rol: 'Asistente', sucursalId: 1 });
    expect(page.state().data).toBeNull();
    harness.detectChanges();
    flushList([actuacion(40)]);
    harness.detectChanges();
    expect(page.rows().map((r) => r.actuacion.id)).toEqual([40]);
  });
  it('una respuesta pendiente de otra identidad no publica datos de la sesión anterior', async () => {
    const h = await RouterTestingHarness.create();
    const page = await h.navigateByUrl('/actuaciones', ActuacionesList);
    const oldRows = http.expectOne((r) => r.url === '/api/actuaciones/pagina');
    const session = TestBed.inject(TestSession);
    session.profile.set({ ...session.profile(), id: 99, rol: 'Asistente', sucursalId: 1 });
    oldRows.flush({ total: 1, pagina: 1, hayRegistros: true, filas: [
      { actuacion: { ...actuacion(32, 91), casoId: 81 }, caso: otroCaso, demandado: otraPersona },
    ] });
    expect(page.state().data).toBeNull();
    h.detectChanges();
    flushList([actuacion(40)]);
    h.detectChanges();
    expect(page.rows().map((row) => row.actuacion.id)).toEqual([40]);
    expect(h.routeNativeElement?.textContent).not.toContain('Otra sucursal');
  });
  it('un detalle de sucursal ajena no revela su contenido', async () => {
    const session = TestBed.inject(TestSession);
    session.profile.set({ ...session.profile(), rol: 'Asistente', sucursalId: 1 });
    const { harness, page } = await detail();
    http.expectOne('/api/actuaciones/30').flush({ ...actuacion(), casoId: 81 });
    http.expectOne('/api/casos/81').flush(otroCaso);
    harness.detectChanges();
    expect(page.state().data).toBeNull();
    expect(page.state().error).toContain('Acceso denegado');
    expect(harness.routeNativeElement?.querySelector('article')).toBeNull();
  });
});

describe('Actuaciones con recuperación real de Session y navegación inicial', () => {
  let http: HttpTestingController;
  beforeEach(() => {
    sessionStorage.clear();
    vi.stubGlobal('BroadcastChannel', undefined);
    TestBed.configureTestingModule({
      providers: [
        provideRouter(routes),
        provideHttpClient(
          withInterceptors([apiErrorInterceptor, credentialsInterceptor, sessionInterceptor]),
        ),
        provideHttpClientTesting(),
        {
          provide: MockStore,
          useFactory: () => {
            throw Error('MockStore no permitido');
          },
        },
      ],
    });
    http = TestBed.inject(HttpTestingController);
  });
  afterEach(() => {
    http.verify();
    TestBed.resetTestingModule();
    vi.unstubAllGlobals();
    sessionStorage.clear();
  });
  for (const url of [
    '/actuaciones?alcance=individual#listado',
    '/actuaciones/30?origen=directo#detalle',
  ]) {
    it('200 retrasado mantiene la URL original ' + url, async () => {
      const h = await RouterTestingHarness.create();
      const navigation = h.navigateByUrl(url);
      await vi.waitFor(() => expect(TestBed.inject(Session).recovering()).toBe(true));
      http.expectNone('/api/actuaciones');
      http.expectNone((r) => r.url === '/api/actuaciones/pagina');
      http.expectNone('/api/actuaciones/30');
      http.expectOne('/api/auth/me').flush({
        usuario: {
          id: 11,
          nombre: 'Admin',
          correo: 'admin@example.test',
          rolId: 1,
          rol: 'Admin',
          sucursalId: null,
        },
        expiresAt: new Date(Date.now() + 3600000).toISOString(),
        persistente: false,
      });
      await navigation;
      h.detectChanges();
      if (url.startsWith('/actuaciones?')) {
        http.expectOne((r) => r.url === '/api/actuaciones/pagina').flush({
          total: 1, pagina: 1, hayRegistros: true,
          filas: [{ actuacion: actuacion(30, 90), caso, demandado: person }],
        });
      } else {
        http.expectOne('/api/actuaciones/30').flush(actuacion());
        http.expectOne('/api/casos/80').flush(caso);
      }
      h.detectChanges();
      expect(TestBed.inject(Router).url).toBe(url);
      http.expectNone('/api/auth/me');
    });
  }
});
