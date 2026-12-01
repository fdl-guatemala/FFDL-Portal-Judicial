import { TestBed } from '@angular/core/testing';
import { provideHttpClient, withInterceptors } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { provideRouter, Router } from '@angular/router';
import { vi } from 'vitest';
import { CaseSummary } from './case-summary';
import { Session } from '../../core/services/session';
import { TestSession } from '../../core/services/session.testing';
import { apiErrorInterceptor } from '../../core/http/api-error';
import { credentialsInterceptor } from '../../core/http/credentials-interceptor';
import { sessionInterceptor } from '../../core/http/session-interceptor';
import { ColumnSelector } from '../../components/column-selector/column-selector';
import { registrationFixture, catalogueFixture } from './registro/registro.testing';
import { CasoDto } from '../../core/models/expediente-api';

const caso = {
  ...registrationFixture.caso,
  grupoId: 20,
  noAsistenciaFinanciera: 'AF-10',
  estadoId: 1,
  tipoJuicioId: 1,
  totalACobrar: 151.5,
  ultimaGestion: '2026-11-05',
};
const casos = [
  caso,
  {
    ...caso,
    id: 81,
    sucursalId: 2,
    correlativo: 10,
    grupoId: null,
    estadoId: 2,
    tipoJuicioId: 2,
    fechaTrasladoJuridico: '2026-10-01',
    noExpediente: 'REAL-11',
  },
];
const people = [
  registrationFixture.demandados[0],
  { ...registrationFixture.demandados[0], id: 91, nombre: 'Segunda persona' },
];
const catalogues = [
  ['sucursales', catalogueFixture.sucursalId],
  ['estados', [...catalogueFixture.estadoId, { id: 2, nombre: 'Archivado', esFinal: true }]],
  ['tiposJuicio', [...catalogueFixture.tipoJuicioId, { id: 2, nombre: 'Otro juicio' }]],
] as const;
const sinEstado = { ...caso, id: 82, estadoId: null };
const sinFecha = { ...caso, id: 82, fechaTrasladoJuridico: null };
const pagina = (lista: CasoDto[], total = lista.length, numero = 1, hayRegistros = total > 0) => ({
  total, pagina: numero, hayRegistros,
  filas: lista.map((c) => ({
    caso: c,
    etiquetas: {
      sucursalId: 'Sucursal ' + c.sucursalId,
      grupoId: c.grupoId ? 'G-20 · Grupo autorizado' : null,
      juzgadoId: null,
      estadoId: c.estadoId === null ? null : c.estadoId === 1 ? 'En proceso' : 'Archivado',
    },
    demandados: c.id === 80 ? people.map((d) => d.nombre).join(', ') : '',
    demandadosResumen: c.id === 80 ? people[0].nombre + ' y 1 más' : '',
    estadoFinal: c.estadoId === 2,
  })),
});

describe('Consulta HTTP real de expedientes (transporte simulado)', () => {
  let http: HttpTestingController;
  beforeEach(() => {
    TestBed.configureTestingModule({
      providers: [
        provideRouter([]),
        provideHttpClient(withInterceptors([apiErrorInterceptor])),
        provideHttpClientTesting(),
        { provide: Session, useExisting: TestSession },
      ],
    });
    http = TestBed.inject(HttpTestingController);
  });
  afterEach(() => http.verify());
  function mount() {
    const fixture = TestBed.createComponent(CaseSummary);
    fixture.detectChanges();
    return fixture;
  }
  function request() {
    return http.expectOne((r) => r.url === '/api/casos/pagina');
  }
  function responder(f: ReturnType<typeof mount>, params: Record<string, string>, lista: CasoDto[],
                    total = lista.length, numero = 1) {
    f.detectChanges();
    const req = request();
    for (const [key, value] of Object.entries(params)) expect(req.request.params.get(key)).toBe(value);
    req.flush(pagina(lista, total, numero, true));
    f.detectChanges();
  }
  it('filtra estado desconocido sin confundir NULL con otro catálogo', () => {
    const f = mount();
    flush([...casos, sinEstado]);
    f.componentInstance.stateFilter.set('unknown');
    responder(f, { estado: 'unknown' }, [sinEstado]);
    expect(f.componentInstance.rows().map(r => r.id)).toEqual([82]);
    f.componentInstance.stateFilter.set('1');
    responder(f, { estado: '1' }, [caso]);
    expect(f.componentInstance.rows().map(r => r.id)).toEqual([80]);
  });
  it('incluye fechas nulas sin filtro y las excluye al aplicar límites de fecha', () => {
    const f = mount();
    flush([...casos, sinFecha]);
    const component = f.componentInstance;
    expect(component.rows().map((r) => r.id)).toContain(82);
    component.from.set('2026-10-01');
    responder(f, { desde: '2026-10-01' }, casos);
    expect(component.rows().map((r) => r.id)).not.toContain(82);
    component.from.set('');
    component.to.set('2026-12-31');
    responder(f, { hasta: '2026-12-31' }, casos);
    expect(component.rows().map((r) => r.id)).not.toContain(82);
    component.to.set('');
    responder(f, {}, [...casos, sinFecha]);
    expect(component.rows().map((r) => r.id)).toContain(82);
  });
  function flush(lista: CasoDto[] = casos) {
    request().flush(pagina(lista));
    for (const [path, body] of catalogues) http.expectOne('/api/' + path).flush(body);
  }
  it('mantiene una fila por ID con correlativos repetidos y varios demandados', () => {
    const f = mount();
    expect(f.componentInstance.state().loading).toBe(true);
    flush();
    f.detectChanges();
    expect(f.componentInstance.rows().map((r) => r.id)).toEqual([80, 81]);
    expect(f.componentInstance.rows()[0]['demandados']).toBe('Persona real, Segunda persona');
    expect(f.nativeElement.querySelectorAll('tbody tr').length).toBe(2);
    expect(f.nativeElement.textContent).not.toContain('Persona de ejemplo');
  });
  it('reproduce las siete columnas de referencia sin Consultar y conserva el resto en Columnas', () => {
    const f = mount();
    flush();
    f.detectChanges();
    const root = f.nativeElement as HTMLElement;
    expect([...root.querySelectorAll('thead th')].map((e) => e.textContent?.trim())).toEqual([
      'Caso',
      'Asistencia financiera',
      'Demandados',
      'Sucursal',
      'Expediente',
      'Estado',
      'Última gestión',
    ]);
    expect(root.querySelector('.breadcrumb')?.textContent).toContain('Portal judicial');
    expect(root.querySelector('h1')?.textContent).toBe('Resumen de expedientes');
    expect(root.querySelector('.result-tools app-column-selector')).toBeTruthy();
    expect(root.querySelector('.listing-table app-pagination')).toBeTruthy();
    expect(f.componentInstance.allFields.some((field) => field.key === 'oficialId')).toBe(true);
    expect(root.textContent).not.toContain('No disponible en esta consulta');
  });
  it.each(['10', 'REAL-10', 'af-10', '  SEGUNDA PERSONA  '])(
    'envía %s al servidor para buscar en todo el alcance',
    (query) => {
      const f = mount();
      flush();
      f.detectChanges();
      f.componentInstance.query.set(query);
      responder(f, { q: query.trim(), pagina: '1' }, query === '10' || query === 'af-10' ? casos : [caso]);
      expect(f.componentInstance.rows().length).toBe(
        query === '10' || query === 'af-10' ? 2 : 1,
      );
      http.expectNone('/api/casos');
      http.expectNone('/api/demandados');
    },
  );
  it('combina sucursal, estado, juicio y rango inclusivo; limpia filtros', () => {
    const f = mount();
    flush();
    const c = f.componentInstance;
    c.branch.set('1');
    c.stateFilter.set('1');
    c.trial.set('1');
    c.from.set('2026-11-04');
    c.to.set('2026-11-04');
    responder(f, { sucursalId: '1', estado: '1', tipoJuicioId: '1', desde: '2026-11-04', hasta: '2026-11-04' }, [caso]);
    expect(c.rows().map((r) => r.id)).toEqual([80]);
    c.to.set('2026-11-03');
    expect(c.invalidDates()).toBe(true);
    expect(c.rows()).toEqual([]);
    c.clearFilters();
    responder(f, { estado: '' }, casos);
    expect(c.rows().length).toBe(2);
  });
  it('ordena por nombres reales y mantiene desempate por ID', () => {
    const f = mount();
    flush();
    const c = f.componentInstance;
    c.order.set('sucursalId');
    responder(f, { orden: 'sucursalId', descendente: 'false' }, casos);
    expect(c.rows().map((r) => r.id)).toEqual([80, 81]);
    c.descending.set(true);
    responder(f, { orden: 'sucursalId', descendente: 'true' }, [...casos].reverse());
    expect(c.rows().map((r) => r.id)).toEqual([81, 80]);
    c.order.set('correlativo');
    responder(f, { orden: 'correlativo' }, casos);
    expect(c.rows().map((r) => r.id)).toEqual([80, 81]);
  });
  it('solicita otra página y reinicia la página al filtrar', () => {
    const f = mount();
    flush();
    const c = f.componentInstance;
    c.size.set(5);
    expect(c.rows()[0].id).toBe(80);
    c.page.set(2);
    responder(f, { pagina: '2', tamano: '5' }, [casos[1]], 6, 2);
    expect(c.rows()[0].id).toBe(81);
    c.query.set('REAL-10');
    expect(c.page()).toBe(1);
    responder(f, { pagina: '1', q: 'REAL-10' }, [caso]);
    expect(c.rows()[0].id).toBe(80);
    http.expectNone('/api/demandados');
  });
  it('aplica columnas sin HTTP y conserva el enlace real incluso sin columnas identificativas', () => {
    const f = mount();
    flush();
    f.detectChanges();
    f.componentInstance.selected.set(['totalACobrar']);
    f.detectChanges();
    expect(f.nativeElement.querySelectorAll('thead th').length).toBe(1);
    expect(f.nativeElement.querySelector('a[href="/casos/registrados/80"]')).toBeTruthy();
    expect(f.nativeElement.querySelector('a[href*="editar"]')).toBeNull();
    expect(f.nativeElement.textContent).toContain('Q\u00a0151.50');
    expect(f.nativeElement.textContent).not.toContain('Sin total agregado en la API');
  });
  it('presenta null como Sin dato y no usa actualizadoEn como última gestión', () => {
    const f = mount();
    flush();
    f.componentInstance.selected.set(['juzgadoId', 'ultimaGestion', 'actualizadoEn']);
    f.detectChanges();
    expect(f.nativeElement.textContent).toContain('Sin dato');
    expect(f.componentInstance.rows()[0]['ultimaGestion']).toBe('2026-11-05');
    expect(f.componentInstance.rows()[0]['actualizadoEn']).toBe(caso.actualizadoEn);
  });
  it('distingue lista vacía de filtros sin coincidencias y evita relaciones innecesarias', () => {
    const f = mount();
    flush([]);
    f.detectChanges();
    expect(f.nativeElement.textContent).toContain('No hay expedientes autorizados registrados');
    http.expectNone('/api/demandados');
    http.expectNone('/api/grupos');
  });
  it('informa ausencia de coincidencias', () => {
    const f = mount();
    flush();
    f.componentInstance.query.set('inexistente');
    responder(f, { q: 'inexistente' }, []);
    expect(f.nativeElement.textContent).toContain('No hay resultados para los filtros');
  });
  it('mantiene filtros avanzados al plegar Más filtros y conserva el botón institucional', () => {
    const f = mount();
    flush();
    f.detectChanges();
    const panel = f.nativeElement.querySelector('#advanced-filters') as HTMLDivElement;
    expect(panel.hidden).toBe(true);
    expect(f.nativeElement.querySelector('.more-toggle')?.textContent).toContain('Más filtros');
    expect(f.nativeElement.querySelector('a[href="/casos/nuevo"]')?.textContent).toContain(
      '+ Nuevo expediente',
    );
    f.componentInstance.trial.set('1');
    f.componentInstance.from.set('2026-11-04');
    f.componentInstance.moreFilters.set(true);
    responder(f, { tipoJuicioId: '1', desde: '2026-11-04' }, [caso]);
    f.componentInstance.moreFilters.set(false);
    f.detectChanges();
    expect(f.componentInstance.rows().map((row) => row.id)).toEqual([80]);
    expect(panel.hidden).toBe(true);
    expect(f.nativeElement.querySelector('.filter-count')?.textContent).toContain('2');
    http.expectNone('/api/casos');
    http.expectNone('/api/demandados');
  });
  it.each([401, 403, 500, 0])('distingue error %s y nunca recurre a mocks', (status) => {
    const f = mount();
    const req = request();
    if (status) req.flush({}, { status, statusText: 'Failure' });
    else req.error(new ProgressEvent('error'));
    for (const [path, body] of catalogues) http.expectOne('/api/' + path).flush(body);
    f.detectChanges();
    expect(f.componentInstance.state().data).toBeNull();
    expect(f.nativeElement.querySelector('[role="alert"]')).toBeTruthy();
    expect(f.nativeElement.querySelector('tbody')).toBeNull();
    expect(f.nativeElement.textContent).not.toContain('Persona de ejemplo');
    http.expectNone('/api/demandados');
  });
  it('descarta datos si falla la página y permite reintento explícito', () => {
    const f = mount();
    request().error(new ProgressEvent('error'));
    for (const [path, body] of catalogues) http.expectOne('/api/' + path).flush(body);
    f.detectChanges();
    expect(f.componentInstance.rows()).toEqual([]);
    f.componentInstance.retry.next();
    expect(f.componentInstance.state().loading).toBe(true);
    flush();
    f.detectChanges();
    expect(f.componentInstance.rows().length).toBe(2);
  });
  it('limpia resultados anteriores al recargar y no emite consultas por fila', () => {
    const f = mount();
    flush();
    f.detectChanges();
    f.componentInstance.retry.next();
    expect(f.componentInstance.rows()).toEqual([]);
    flush();
    f.detectChanges();
    f.componentInstance.order.set('grupoId');
    responder(f, { orden: 'grupoId' }, casos);
    f.componentInstance.selected.set(['grupoId']);
    http.expectNone('/api/grupos/20');
    http.expectNone('/api/demandados?casoId=80');
  });
  it.each(['Admin', 'Gerencia general', 'Auditoria', 'Jefe de operaciones'])(
    'conserva lectura global para %s',
    (rol) => {
      TestBed.inject(TestSession).profile.set({ id: 10, nombre: 'Prueba', rol, sucursalId: null });
      const f = mount();
      flush();
      f.detectChanges();
      expect(f.componentInstance.rows().length).toBe(2);
      expect(!!f.nativeElement.querySelector('a[href="/casos/nuevo"]')).toBe(rol === 'Admin');
    },
  );
  it.each(['Asistente', 'Asesor legal', 'Gerente de sucursal'])(
    'limita presentación y catálogo de %s a su sucursal',
    (rol) => {
      TestBed.inject(TestSession).profile.set({ id: 10, nombre: 'Prueba', rol, sucursalId: 1 });
      const f = mount();
      request().flush(pagina([caso]));
      http.expectOne('/api/sucursales/1').flush(catalogueFixture.sucursalId[0]);
      for (const [path, body] of catalogues.slice(1)) http.expectOne('/api/' + path).flush(body);
      f.detectChanges();
      expect(f.componentInstance.rows().map((r) => r.id)).toEqual([80]);
      expect(f.componentInstance.branches().map((b) => b.id)).toEqual([1]);
    },
  );
  it.each(['Asistente', 'Asesor legal', 'Gerente de sucursal', 'Desconocido'])(
    'sin sucursal no interpreta %s como global',
    (rol) => {
      TestBed.inject(TestSession).profile.set({ id: 10, nombre: 'Prueba', rol, sucursalId: null });
      const f = mount();
      expect(f.componentInstance.rows()).toEqual([]);
      http.expectNone('/api/casos');
    },
  );
  it('cancela la petición y oculta datos al cerrar sesión', () => {
    const f = mount();
    const req = request();
    const catalogs = http.match((r) => catalogues.some(([path]) => r.url === '/api/' + path));
    TestBed.inject(TestSession).logout();
    expect(f.componentInstance.rows()).toEqual([]);
    f.detectChanges();
    expect(req.cancelled).toBe(true);
    expect(catalogs.every((catalog) => catalog.cancelled)).toBe(true);
  });
  it('borra datos de una identidad anterior inmediatamente', () => {
    const f = mount();
    flush();
    f.detectChanges();
    TestBed.inject(TestSession).profile.set({
      id: 99,
      nombre: 'Otra identidad',
      rol: 'Auditoria',
      sucursalId: null,
    });
    expect(f.componentInstance.rows()).toEqual([]);
    f.detectChanges();
    flush();
    f.detectChanges();
    expect(f.componentInstance.rows().length).toBe(2);
  });
});

describe('Selector de columnas compatible', () => {
  function mount(staged: boolean) {
    const f = TestBed.createComponent(ColumnSelector);
    f.componentRef.setInput('fields', [
      { key: 'a', label: 'A' },
      { key: 'b', label: 'B' },
    ]);
    f.componentRef.setInput('selected', ['a']);
    f.componentRef.setInput('defaults', ['a']);
    f.componentRef.setInput('staged', staged);
    f.detectChanges();
    return f;
  }
  it('conserva selección inmediata de los módulos existentes', () => {
    const f = mount(false);
    f.componentInstance.toggle('b');
    expect(f.componentInstance.selected()).toEqual(['a', 'b']);
  });
  it('permite aplicar, cancelar y restablecer sin persistencia', () => {
    const f = mount(true);
    const c = f.componentInstance;
    c.opened(true);
    c.toggle('b');
    expect(c.selected()).toEqual(['a']);
    c.opened(false);
    expect(c.draft()).toEqual(['a']);
    c.toggle('b');
    c.apply();
    expect(c.selected()).toEqual(['a', 'b']);
    c.reset();
    expect(c.draft()).toEqual(['a']);
    expect(c.selected()).toEqual(['a', 'b']);
  });
  it('impide aplicar una selección vacía', () => {
    const f = mount(true);
    const c = f.componentInstance;
    c.opened(true);
    c.toggle('a');
    c.apply();
    expect(c.selected()).toEqual(['a']);
  });
});

describe('Listado con sesión e interceptores 3B', () => {
  it.each([401, 403])('trata %s con la sesi?n vigente', async (status) => {
    TestBed.configureTestingModule({
      providers: [
        provideRouter([]),
        provideHttpClient(
          withInterceptors([apiErrorInterceptor, credentialsInterceptor, sessionInterceptor]),
        ),
        provideHttpClientTesting(),
      ],
    });
    const http = TestBed.inject(HttpTestingController),
      session = TestBed.inject(Session);
    vi.spyOn(TestBed.inject(Router), 'navigate').mockResolvedValue(true);
    const user = {
      id: 11,
      nombre: 'Prueba',
      correo: 'fixture@example.test',
      rolId: 1,
      rol: 'Admin',
      sucursalId: null,
    };
    session.login({ correo: user.correo, contrasena: 'solo-prueba' }).subscribe();
    http.expectOne('/api/auth/csrf').flush(null);
    http.expectOne('/api/auth/login').flush({
      expiresAt: new Date(Date.now() + 3600000).toISOString(),
      persistente: false,
      usuario: user,
    });
    http.expectOne('/api/auth/me').flush({
      usuario: user,
      expiresAt: new Date(Date.now() + 3600000).toISOString(),
      persistente: false,
    });
    const f = TestBed.createComponent(CaseSummary);
    f.detectChanges();
    const request = http.expectOne((r) => r.url === '/api/casos/pagina');
    const book = http.match((r) => catalogues.some(([path]) => r.url === '/api/' + path));
    expect(request.request.headers.has('Authorization')).toBe(false);
    expect(request.request.withCredentials).toBe(true);
    request.flush({}, { status, statusText: 'Unauthorized or forbidden' });
    f.detectChanges();
    expect(session.authenticated()).toBe(status === 403);
    expect(f.componentInstance.rows()).toEqual([]);
    for (const r of book) if (!r.cancelled) r.flush([]);
    http.verify();
  });
});
