import { provideHttpClient, withXsrfConfiguration } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { Router, provideRouter } from '@angular/router';
import { RouterTestingHarness } from '@angular/router/testing';
import { Subject } from 'rxjs';
import { routes } from '../../app.routes';
import { Session } from '../../core/services/session';
import { ExcelAbogado } from './excel-abogado';
import { RevisionMigracion } from './revision-migracion';

function verificarHttp(http: HttpTestingController) {
  const capability = '/api/importaciones/excel-abogado/analisis/migracion-laboratorio/actuaciones-pendientes/revision';
  http.match({ url: capability, method: 'GET' }).filter(request => !request.cancelled)
    .forEach(request => request.flush({ enabled: false }));
  http.verify();
}

describe('Acceso a las rutas Importaciones', () => {
  for (const [rol, simulacion, ruta, permitida, historicalExcel] of [
    ['Admin', false, '/importaciones/excel-abogado', true, true],
    ['Admin', false, '/importaciones/revision', true, true],
    ['Asistente', false, '/importaciones/excel-abogado', true, true],
    ['Asesor legal', false, '/importaciones/excel-abogado', true, true],
    ['Asistente', false, '/importaciones/excel-abogado', false, false],
    ['Asistente', false, '/importaciones/revision', false, true],
    ['Admin', true, '/importaciones/excel-abogado', false, false],
  ] as const) {
    it(`valida ${ruta} para ${rol}, simulación ${simulacion}, capacidad ${historicalExcel}`, async () => {
      TestBed.configureTestingModule({
        providers: [provideRouter(routes), provideHttpClient(), provideHttpClientTesting()],
      });
      const http = TestBed.inject(HttpTestingController);
      const harness = await RouterTestingHarness.create();
      const navegacion = harness.navigateByUrl(ruta);
      await vi.waitFor(() => expect(TestBed.inject(Session).recovering()).toBe(true));
      http.expectOne('/api/auth/me').flush({
        usuario: { id: 1, rol, sucursalId: null, nombre: 'Prueba', correo: 'demo@example.test' },
        expiresAt: new Date(Date.now() + 3_600_000).toISOString(),
        persistente: false,
        historicalExcel,
        vistaPrevia: { activa: simulacion, rol: simulacion ? 'Admin' : null, sucursalId: null, revision: '0' },
      });
      await navegacion;
      expect(TestBed.inject(Router).url).toBe(permitida ? ruta : '/acceso-denegado');
      verificarHttp(http);
    });
  }
});

describe('Preparación histórica sin escrituras', () => {
  const cambios = new Subject<void>();
  const api = '/api/importaciones/excel-abogado/analisis';
  const id = '5fb934fc-b1ec-4a05-b178-be245e3e8a18';

  beforeEach(() => {
    TestBed.configureTestingModule({ providers: [
      provideRouter([]), provideHttpClient(withXsrfConfiguration({ cookieName: 'XSRF-TOKEN' })), provideHttpClientTesting(),
      { provide: Session, useValue: { canVisit: () => true, contextChanges: cambios, denyHistoricalExcel: vi.fn() } },
    ] });
  });

  function seleccion(archivo: File): Event {
    return { target: { files: [archivo] } } as unknown as Event;
  }

  function excel(nombre = 'sintetico.xlsx'): File {
    const archivo = new File(['datos'], nombre);
    vi.spyOn(archivo, 'slice').mockReturnValue({
      arrayBuffer: async () => new Uint8Array([80, 75, 3, 4]).buffer,
    } as Blob);
    return archivo;
  }

  function resumen() {
    return { id, dryRun: true, generatedAt: new Date().toISOString(),
      expiresAt: new Date(Date.now() + 900_000).toISOString(), fileName: 'sintetico.xlsx',
      sheets: 3, cases: 26, parties: 27, actions: 28, linkedActions: 11, pendingActions: 16,
      issues: 17, catalogConflicts: 0, possibleDuplicates: 7, casesRequiringReview: 18 };
  }

  function pagina(http: HttpTestingController, tipo: string, page = '0') {
    return http.expectOne(req => req.url === api + '/' + id + '/' + tipo &&
      req.params.get('page') === page && req.params.get('size') === '25');
  }

  const grupos = 'correspondencias-agrupadas';
  const detalle = {
    group: { number: 1, catalog: 'juzgados', original: ' Juzgádo Alfa ', occurrences: 3, eligible: 2, comparisons: ['PROPOSAL'] },
    cells: [
      { cellId: '1:juzgados', caseNumber: 1, origin: { sheet: 1, row: 2, column: 6 }, blockedReason: null },
      { cellId: '2:juzgados', caseNumber: 2, origin: null, blockedReason: null },
      { cellId: '3:juzgados', caseNumber: 3, origin: null, blockedReason: 'BRANCH_UNVERIFIED' },
    ],
    candidates: [{ id: 41, name: 'Juzgado Alfa', catalog: 'juzgados', fingerprint: 'huella-sintetica' }],
    selectableDestinationId: 41,
  };

  async function abrirGrupo(decisionRegistry = false) {
    const fixture = TestBed.createComponent(ExcelAbogado);
    const componente = fixture.componentInstance;
    const http = TestBed.inject(HttpTestingController);
    await componente.seleccionar(seleccion(excel()));
    componente.analizar();
    http.expectOne('/api/auth/csrf').flush(null);
    http.expectOne(api).flush(resumen());
    pagina(http, 'expedientes').flush({ items: [], page: 0, size: 25, total: 0 });
    componente.cambiarSeccion(grupos);
    const lista = pagina(http, grupos);
    expect(lista.request.method).toBe('GET');
    lista.flush({ items: [detalle.group], page: 0, size: 25, total: 33 });
    fixture.detectChanges();
    const pantalla: HTMLElement = fixture.nativeElement;
    pantalla.querySelector<HTMLButtonElement>('button[aria-label^="Revisar Juzgado"]')?.click();
    const consulta = () => http.expectOne({ method: 'GET', url: api + '/' + id + '/' + grupos + '/1' });
    consulta().flush({ ...detalle, decisionRegistry });
    return { fixture, componente, http, pantalla, consulta };
  }

  it('envía únicamente el conjunto confirmado y reutiliza el identificador al reintentar', async () => {
    const { componente, fixture, http, pantalla } = await abrirGrupo(true);
    fixture.detectChanges();
    const url = api + '/' + id + '/' + grupos + '/1/decisiones';
    const historial = () => http.expectOne(req => req.url === url && req.method === 'GET' && req.params.get('page') === '0');
    historial().flush([]);
    componente.elegirDestino('41');
    componente.prepararSimulacion();
    fixture.detectChanges();
    const boton = (texto: string) => Array.from(pantalla.querySelectorAll('button')).find(b => b.textContent?.trim() === texto)!;
    boton('Guardar propuesta').click();
    fixture.detectChanges();
    const motivo = pantalla.querySelector<HTMLTextAreaElement>('#motivo-correspondencia')!;
    expect(boton('Confirmar guardar propuesta').disabled).toBe(true);
    motivo.value = 'Cotejo sintético';
    motivo.dispatchEvent(new Event('input'));
    fixture.detectChanges();
    boton('Confirmar guardar propuesta').click();
    http.expectOne('/api/auth/csrf').flush(null);
    const primera = http.expectOne({ url, method: 'POST' });
    expect(primera.request.body).toMatchObject({ operation: 'PROPOSE', destinationId: 41,
      cellIds: ['1:juzgados', '2:juzgados'], confirmed: true, reason: 'Cotejo sintético' });
    primera.flush({}, { status: 503, statusText: 'Service Unavailable' });
    fixture.detectChanges();
    boton('Confirmar guardar propuesta').click();
    http.expectOne('/api/auth/csrf').flush(null);
    const reintento = http.expectOne({ url, method: 'POST' });
    expect(reintento.request.body).toEqual(primera.request.body);
    reintento.flush({ id: 'id-sintetico', version: 0, state: 'PROPOSED' });
    historial().flush([]);
    fixture.detectChanges();
    expect(pantalla.textContent).toContain('Propuesta en el registro de laboratorio.');
    verificarHttp(http);
  });

  it('muestra el valor exacto y simula solo la lista cerrada desde el detalle autorizado', async () => {
    const { componente, fixture, http, pantalla, consulta } = await abrirGrupo();
    expect(pantalla.querySelector('.valor-original')?.textContent).toBe(' Juzgádo Alfa ');
    expect(componente.resultado()?.pagina.total).toBe(33);
    componente.elegirDestino('41');
    componente.prepararSimulacion();
    fixture.detectChanges();
    expect(pantalla.textContent).toContain('Sucursal sin acreditar');
    expect(pantalla.textContent).toContain('Propuesta sin aprobar');
    expect(pantalla.querySelector('ol')?.textContent).toContain('Hoja 1, fila 2, columna 6');
    expect(pantalla.querySelector('ol')?.textContent).not.toContain('Expediente 3');
    componente.elegirDestino('42');
    expect(componente.simulacion()).toBeNull();
    componente.confirmarSimulacion();
    componente.elegirDestino('41');
    componente.prepararSimulacion();
    componente.confirmarSimulacion();
    consulta().flush(detalle);
    fixture.detectChanges();
    expect(pantalla.textContent).toContain('Simulación completada. La decisión aún no puede aplicarse.');
    http.expectNone(request => request.method !== 'GET');
    componente.cambiarPagina(2);
    pagina(http, grupos, '1').flush({ items: [], page: 1, size: 25, total: 33 });
    expect(componente.grupo()).toBeNull();
    expect(componente.simulacion()).toBeNull();
    verificarHttp(http);
  });

  it('descarta la simulación si el destino deja de estar respaldado por el cotejo', async () => {
    const { componente, http, consulta } = await abrirGrupo();
    componente.elegirDestino('41');
    componente.prepararSimulacion();
    componente.confirmarSimulacion();
    consulta().flush({ ...detalle, selectableDestinationId: null, group: { ...detalle.group, eligible: 0 } });
    expect(componente.simulacion()).toBeNull();
    expect(componente.simulada()).toBe(false);
    expect(componente.error()).toContain('cambiaron');
    verificarHttp(http);
  });

  it.each(['contexto', 'vencimiento'])('descarta una simulación pendiente al perder %s', async motivo => {
    const { componente, http, consulta } = await abrirGrupo();
    componente.elegirDestino('41');
    componente.prepararSimulacion();
    componente.confirmarSimulacion();
    const pendiente = consulta();
    if (motivo === 'contexto') {
      cambios.next();
      expect(pendiente.cancelled).toBe(true);
    } else {
      pendiente.flush({ code: 'ANALYSIS_NOT_AVAILABLE' }, { status: 404, statusText: 'Not Found' });
    }
    expect(componente.grupo()).toBeNull();
    expect(componente.simulacion()).toBeNull();
    expect(componente.resumen()).toBeNull();
    verificarHttp(http);
  });

  it('descarta el archivo y la captura si se pierde autorización durante una consulta', async () => {
    const fixture = TestBed.createComponent(ExcelAbogado);
    const componente = fixture.componentInstance;
    const router = TestBed.inject(Router);
    vi.spyOn(router, 'navigateByUrl').mockResolvedValue(true);
    const http = TestBed.inject(HttpTestingController);
    await componente.seleccionar(seleccion(excel()));
    componente.analizar();
    http.expectOne('/api/auth/csrf').flush(null);
    http.expectOne(api).flush(resumen());
    pagina(http, 'expedientes').flush({ code: 'HISTORICAL_ACCESS_REQUIRED' }, { status: 403, statusText: 'Forbidden' });
    expect(componente.resumen()).toBeNull();
    expect(componente.archivo()).toBeNull();
    expect(TestBed.inject(Session).denyHistoricalExcel).toHaveBeenCalledOnce();
    expect(router.navigateByUrl).toHaveBeenCalledWith('/acceso-denegado', { replaceUrl: true });
    verificarHttp(http);
  });

  it('rechaza extensión incorrecta o firma ajena a Office Open XML', async () => {
    const fixture = TestBed.createComponent(ExcelAbogado);
    const componente = fixture.componentInstance;
    await componente.seleccionar(seleccion(new File(['datos'], 'archivo.csv')));
    expect(componente.error()).toContain('.xlsx');
    const archivo = new File(['datos'], 'archivo.xlsx');
    vi.spyOn(archivo, 'slice').mockReturnValue({
      arrayBuffer: async () => new Uint8Array([1, 2, 3, 4]).buffer,
    } as Blob);
    await componente.seleccionar(seleccion(archivo));
    expect(componente.error()).toContain('Open XML');
    expect(componente.archivo()).toBeNull();
    verificarHttp(TestBed.inject(HttpTestingController));
  });

  it('muestra metadatos y mantiene bloqueada la migración definitiva', async () => {
    const fixture = TestBed.createComponent(ExcelAbogado);
    const archivo = new File(['datos'], 'sintetico.xlsm');
    vi.spyOn(archivo, 'slice').mockReturnValue({
      arrayBuffer: async () => new Uint8Array([80, 75, 3, 4]).buffer,
    } as Blob);
    await fixture.componentInstance.seleccionar(seleccion(archivo));
    fixture.detectChanges();
    const contenido: HTMLElement = fixture.nativeElement;
    expect(contenido.textContent).toContain('sintetico.xlsm');
    expect(contenido.textContent).toContain('Analizar Excel');
    expect(contenido.textContent).toContain('Migración definitiva');
    expect(contenido.querySelectorAll('button')).toHaveLength(2);
    cambios.next();
    fixture.detectChanges();
    expect(contenido.textContent).not.toContain('sintetico.xlsm');
    verificarHttp(TestBed.inject(HttpTestingController));
  });

  it('envía multipart con CSRF, evita dobles envíos, y pagina las tres secciones desde el servidor', async () => {
    const fixture = TestBed.createComponent(ExcelAbogado);
    const componente = fixture.componentInstance;
    const http = TestBed.inject(HttpTestingController);
    await componente.seleccionar(seleccion(excel()));
    document.cookie = 'XSRF-TOKEN=csrf-sintetico; Path=/';
    try {
      componente.analizar();
      componente.analizar();
      expect(componente.analizando()).toBe(true);
      http.expectOne('/api/auth/csrf').flush(null);
      const req = http.expectOne(api);
      expect(req.request.method).toBe('POST');
      expect(req.request.headers.get('X-XSRF-TOKEN')).toBe('csrf-sintetico');
      expect(req.request.body.get('file').name).toBe('sintetico.xlsx');
      req.flush(resumen());
      expect(componente.analizando()).toBe(false);
      expect(componente.conteos().find(item => item.etiqueta === 'Expedientes identificados')?.cantidad).toBe(26);
      expect(componente.conteos().some(item => item.etiqueta === 'Actuaciones omitidas')).toBe(false);
      componente.actualizarResumen();
      http.expectOne(api + '/' + id).flush(resumen());
      const origin = { sheet: 1, row: 2, column: 5 };
      const exp = { number: 1, origin, status: 'REVIEW_REQUIRED', possibleDuplicate: true, parties: ['Persona sintética'],
        linkedSheets: [], catalogs: [{ catalog: 'juzgados', status: 'PENDING',
          reason: 'CURRENT_DATABASE_VERIFICATION_REQUIRED', source: { origin, original: 'Juzgado sintético' },
          comparison: { status: 'NOT_CHECKED', exactMatch: false, candidateCount: 0, candidates: [] } }] };
      pagina(http, 'expedientes').flush({ items: [exp], page: 0, size: 25, total: 26 });
      fixture.detectChanges();
      expect(fixture.nativeElement.textContent).toContain('Revisión requerida');
      expect(fixture.nativeElement.textContent).toContain('Juzgado · Pendiente');
      componente.cambiarPagina(2);
      pagina(http, 'expedientes', '1').flush({ items: [], page: 1, size: 25, total: 26 });
      for (const tipo of ['actuaciones', 'incidencias'] as const) {
        componente.cambiarSeccion(tipo);
        pagina(http, tipo).flush({ items: [], page: 0, size: 25, total: 26 });
        componente.cambiarPagina(2);
        pagina(http, tipo, '1').flush({ items: [], page: 1, size: 25, total: 26 });
      }
      verificarHttp(http);
    } finally {
      document.cookie = 'XSRF-TOKEN=; Max-Age=0; Path=/';
    }
  });

  it('conserva el filtro de expedientes al revisar sus relaciones y usa los totales del servidor', async () => {
    const fixture = TestBed.createComponent(ExcelAbogado);
    const componente = fixture.componentInstance;
    const http = TestBed.inject(HttpTestingController);
    const pantalla: HTMLElement = fixture.nativeElement;
    await componente.seleccionar(seleccion(excel()));
    componente.analizar();
    http.expectOne('/api/auth/csrf').flush(null);
    http.expectOne(api).flush(resumen());
    pagina(http, 'expedientes').flush({ items: [], page: 0, size: 25, total: 26 });
    componente.cambiarFiltro('REVIEW');
    const soloRevision = pagina(http, 'expedientes');
    expect(soloRevision.request.params.get('reviewOnly')).toBe('true');
    soloRevision.flush({ items: [], page: 0, size: 25, total: 18 });

    componente.revisarRelacionado(2, 'incidencias');
    const incidencias = pagina(http, 'incidencias');
    expect(incidencias.request.params.get('caseNumber')).toBe('2');
    incidencias.flush({ items: [], page: 0, size: 25, total: 0 });
    fixture.detectChanges();
    expect(pantalla.textContent).toContain('No se detectaron incidencias asociadas');
    componente.cambiarFiltro('ERROR');
    const errores = pagina(http, 'incidencias');
    expect(errores.request.params.get('caseNumber')).toBe('2');
    expect(errores.request.params.get('severity')).toBe('ERROR');
    errores.flush({ items: [{ origin: { sheet: 2, row: 7, column: 1 }, category: 'ACTION', severity: 'ERROR',
      code: 'DATE_INVALID', caseNumber: 2, actionNumber: 5, description: 'Revise la fecha.', reviewRequired: true }],
    page: 0, size: 25, total: 27 });
    fixture.detectChanges();
    expect(pantalla.textContent).toContain('Actuación 5 del análisis');
    expect(pantalla.textContent).toContain('Requiere revisión');
    expect(componente.resultado()?.pagina.total).toBe(27);
    expect(componente.conteos().find(item => item.etiqueta === 'Incidencias')?.cantidad).toBe(17);
    componente.volverAExpedientes();
    const volver = pagina(http, 'expedientes');
    expect(volver.request.params.get('reviewOnly')).toBe('true');
    volver.flush({ items: [], page: 0, size: 25, total: 18 });
    verificarHttp(http);
  });

  it('distingue propuestas, coincidencias y referencias sin cotejar', async () => {
    const fixture = TestBed.createComponent(ExcelAbogado);
    const componente = fixture.componentInstance;
    const http = TestBed.inject(HttpTestingController);
    await componente.seleccionar(seleccion(excel()));
    componente.analizar();
    http.expectOne('/api/auth/csrf').flush(null);
    http.expectOne(api).flush(resumen());
    pagina(http, 'expedientes').flush({ items: [], page: 0, size: 25, total: 0 });
    componente.cambiarSeccion('referencias-catalogo');
    const primera = pagina(http, 'referencias-catalogo');
    const items = ['LITERAL', 'PROPOSAL', 'MULTIPLE', 'NO_MATCH', 'NOT_CHECKED'].map(status => ({
      caseNumber: 1, reference: { catalog: 'juzgados', status: 'PENDING', source: null,
        reason: 'CURRENT_DATABASE_VERIFICATION_REQUIRED', comparison: { status, exactMatch: status === 'LITERAL',
          candidateCount: 0, candidates: [] } },
    }));
    primera.flush({ items, page: 0, size: 25, total: 33 });
    fixture.detectChanges();
    const pantalla: HTMLElement = fixture.nativeElement;
    expect(pantalla.textContent).toContain('Coincidencia literal');
    expect(pantalla.textContent).toContain('Propuesta sin aprobar');
    expect(pantalla.textContent).toContain('Múltiples candidatos');
    expect(pantalla.textContent).toContain('Sin coincidencia');
    expect(pantalla.textContent).toContain('Sin cotejar.');
    expect(pantalla.textContent).not.toContain('Confirmada');
    componente.cambiarFiltro('PROPOSAL');
    const propuestas = pagina(http, 'referencias-catalogo');
    expect(propuestas.request.params.get('comparison')).toBe('PROPOSAL');
    propuestas.flush({ items: [items[1]], page: 0, size: 25, total: 1 });
    verificarHttp(http);
  });

  it('cancela el POST al cambiar el contexto y permite sustituir el archivo', async () => {
    const fixture = TestBed.createComponent(ExcelAbogado);
    const componente = fixture.componentInstance;
    const http = TestBed.inject(HttpTestingController);
    await componente.seleccionar(seleccion(excel()));
    componente.analizar();
    http.expectOne('/api/auth/csrf').flush(null);
    const pendiente = http.expectOne(api);
    cambios.next();
    expect(pendiente.cancelled).toBe(true);
    expect(componente.archivo()).toBeNull();
    expect(componente.resumen()).toBeNull();
    await componente.seleccionar(seleccion(excel('otro.xlsm')));
    expect(componente.archivo()?.nombre).toBe('otro.xlsm');
    componente.limpiar();
    expect(componente.archivo()).toBeNull();
  });

  it('rechaza archivos mayores de 20 MiB sin iniciar una solicitud', async () => {
    const fixture = TestBed.createComponent(ExcelAbogado);
    const grande = excel();
    Object.defineProperty(grande, 'size', { value: 20 * 1024 * 1024 + 1 });
    await fixture.componentInstance.seleccionar(seleccion(grande));
    fixture.componentInstance.analizar();
    expect(fixture.componentInstance.error()).toContain('20 MiB');
    verificarHttp(TestBed.inject(HttpTestingController));
  });

  it('descarta una lectura tardía del archivo al perder el contexto', async () => {
    const fixture = TestBed.createComponent(ExcelAbogado);
    const componente = fixture.componentInstance;
    const archivo = excel();
    let terminar!: (firma: ArrayBuffer) => void;
    const lectura = new Promise<ArrayBuffer>(resolve => { terminar = resolve; });
    vi.mocked(archivo.slice).mockReturnValue({ arrayBuffer: () => lectura } as Blob);
    const seleccionPendiente = componente.seleccionar(seleccion(archivo));
    cambios.next();
    terminar(new Uint8Array([80, 75, 3, 4]).buffer);
    await seleccionPendiente;
    expect(componente.archivo()).toBeNull();
    expect(componente.validando()).toBe(false);
    verificarHttp(TestBed.inject(HttpTestingController));
  });

  it('cancela las consultas al vencer mientras conserva el archivo para reintentar', async () => {
    vi.useFakeTimers();
    try {
      const fixture = TestBed.createComponent(ExcelAbogado);
      const componente = fixture.componentInstance;
      const http = TestBed.inject(HttpTestingController);
      await componente.seleccionar(seleccion(excel()));
      componente.analizar();
      http.expectOne('/api/auth/csrf').flush(null);
      http.expectOne(api).flush(resumen());
      const pendiente = pagina(http, 'expedientes');
      vi.advanceTimersByTime(900_000);
      expect(pendiente.cancelled).toBe(true);
      expect(componente.resumen()).toBeNull();
      expect(componente.archivo()?.nombre).toBe('sintetico.xlsx');
      expect(componente.error()).toContain('venció');
      verificarHttp(http);
    } finally {
      vi.useRealTimers();
    }
  });

  it('retira el resultado al vencer y presenta el 404 como no disponible', async () => {
    const fixture = TestBed.createComponent(ExcelAbogado);
    const componente = fixture.componentInstance;
    const http = TestBed.inject(HttpTestingController);
    await componente.seleccionar(seleccion(excel()));
    componente.analizar();
    http.expectOne('/api/auth/csrf').flush(null);
    http.expectOne(api).flush({ ...resumen(), expiresAt: new Date(Date.now() - 1).toISOString() });
    expect(componente.resumen()).toBeNull();
    expect(componente.error()).toContain('venció o ya no está disponible');
    componente.analizar();
    http.expectOne('/api/auth/csrf').flush(null);
    http.expectOne(api).flush(resumen());
    pagina(http, 'expedientes').flush({ code: 'ANALYSIS_NOT_AVAILABLE' }, { status: 404, statusText: 'Not Found' });
    expect(componente.resumen()).toBeNull();
    expect(componente.resultado()).toBeNull();
    expect(componente.archivo()).not.toBeNull();
    expect(componente.error()).toContain('venció o ya no está disponible');
  });

  it('lee propuestas, variantes y aprobaciones de un resumen local sin aplicar decisiones', async () => {
    const fixture = TestBed.createComponent(RevisionMigracion);
    fixture.detectChanges();
    const contenido: HTMLElement = fixture.nativeElement;
    expect(contenido.textContent).toContain('No hay un resumen abierto');
    const archivo = new File(['resumen'], 'resumen-h2a10.txt');
    Object.defineProperty(archivo, 'text', { value: async () => [
      'RULE=H2A.10-1', 'DRY_RUN=true', 'WRITES=0', 'DATABASE_CAPTURED_AT=2026-10-01T12:00:00Z',
      'PROPOSALS=7', 'VARIANT_PAIRS=2', 'APPROVALS_APPLIED=0', 'NOMBRE=SINTETICO-PRIVADO',
    ].join('\n') });
    await fixture.componentInstance.abrir(seleccion(archivo));
    fixture.detectChanges();
    expect(contenido.querySelector('table')?.textContent).toContain('Propuestas de catálogo7');
    expect(contenido.textContent).toContain('H2B permanece bloqueada');
    expect(contenido.textContent).not.toContain('SINTETICO-PRIVADO');
    verificarHttp(TestBed.inject(HttpTestingController));
  });
});
