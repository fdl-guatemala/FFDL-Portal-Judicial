import { TestBed } from '@angular/core/testing';
import { provideHttpClient, withInterceptors } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ActivatedRoute, convertToParamMap, provideRouter } from '@angular/router';
import { BehaviorSubject, of } from 'rxjs';
import { CaseDetail } from './case-detail';
import { Session } from '../../core/services/session';
import { TestSession } from '../../core/services/session.testing';
import { RegistroCatalogos } from '../../core/services/registro-catalogos';
import { apiErrorInterceptor } from '../../core/http/api-error';
import { catalogueFixture, registrationFixture } from './registro/registro.testing';

const caso = registrationFixture.caso;
const person = registrationFixture.demandados[0];
const history = [
  {
    id: 1,
    casoId: 80,
    demandadoId: null,
    fecha: '2026-11-02',
    descripcion: 'General',
    usuarioId: 5,
    version: 0,
  },
  {
    id: 2,
    casoId: 80,
    demandadoId: 90,
    fecha: '2026-11-03',
    descripcion: 'Individual',
    usuarioId: 6,
    version: 1,
  },
  {
    id: 3,
    casoId: 80,
    demandadoId: 91,
    fecha: '2026-11-03',
    descripcion: 'Otra persona',
    usuarioId: 6,
    version: 0,
  },
  {
    id: 4,
    casoId: 81,
    demandadoId: null,
    fecha: '2026-11-04',
    descripcion: 'Otro caso',
    usuarioId: 7,
    version: 0,
  },
];
const docs = [null, 90, 91].map((demandadoId, i) => ({
  id: i + 1,
  casoId: 80,
  demandadoId,
  nombre: 'Documento ' + i,
  tipo: 'application/pdf',
  tamanoBytes: i === 0 ? 0 : 100,
  subidoPor: 7,
  subidoEn: '2026-11-04T12:00:00',
  version: 0,
  ruta: '/servidor/privado/secreto.pdf',
}));
describe('Fichas reales 3E', () => {
  let http: HttpTestingController;
  let params: BehaviorSubject<ReturnType<typeof convertToParamMap>>;
  let query: BehaviorSubject<ReturnType<typeof convertToParamMap>>;
  function setup(individual = false, id = '80') {
    params = new BehaviorSubject(convertToParamMap({ id }));
    query = new BehaviorSubject(convertToParamMap(individual ? { casoId: '80' } : {}));
    TestBed.configureTestingModule({
      providers: [
        provideRouter([]),
        provideHttpClient(withInterceptors([apiErrorInterceptor])),
        provideHttpClientTesting(),
        { provide: Session, useExisting: TestSession },
        { provide: RegistroCatalogos, useValue: { load: () => of(catalogueFixture) } },
        {
          provide: ActivatedRoute,
          useValue: {
            paramMap: params,
            queryParamMap: query,
            snapshot: { data: { individual }, paramMap: params.value, queryParamMap: query.value },
          },
        },
      ],
    });
    http = TestBed.inject(HttpTestingController);
    const f = TestBed.createComponent(CaseDetail);
    f.detectChanges();
    return f;
  }
  function root(individual = false) {
    if (individual) http.expectOne('/api/demandados/90').flush(person);
    http.expectOne('/api/casos/80').flush(caso);
  }
  function related(individual = false) {
    if (!individual)
      http
        .expectOne('/api/demandados?casoId=80')
        .flush([person, { ...person, id: 99, casoId: 81, nombre: 'Intruso' }]);
    http
      .expectOne('/api/actuaciones?casoId=80' + (individual ? '&demandadoId=90' : ''))
      .flush(history);
    http.expectOne('/api/documentos?casoId=80').flush(docs);
  }
  afterEach(() => http?.verify());
  it('carga el caso por URL, conserva importes y excluye relaciones ajenas', () => {
    const f = setup();
    root();
    related();
    f.detectChanges();
    const d = f.componentInstance.state().data!;
    expect(d.demandados.data?.map((p) => p.id)).toEqual([90]);
    expect(d.actuaciones.data?.map((a) => a.id)).toEqual([3, 2, 1]);
    expect(f.nativeElement.textContent).not.toContain('Intruso');
    expect(f.nativeElement.querySelector('a.open').getAttribute('href')).toBe(
      '/demandados/90?casoId=80',
    );
    expect(f.nativeElement.querySelector('input,select,textarea')).toBeNull();
  });
  it('valida pertenencia antes de las secciones individuales y combina generales e individuales', () => {
    const f = setup(true, '90');
    http.expectNone('/api/casos/80');
    http.expectNone((r) => r.url === '/api/actuaciones');
    root(true);
    related(true);
    f.detectChanges();
    expect(f.componentInstance.state().data?.actuaciones.data?.map((a) => a.id)).toEqual([2, 1]);
    expect(f.componentInstance.state().data?.documentos.data?.map((a) => a.id)).toEqual([1, 2]);
    expect(f.nativeElement.textContent).not.toContain('Otra persona');
    expect(f.nativeElement.querySelectorAll('.chronology article').length).toBe(2);
  });
  it('rechaza demandado de otro caso sin consultar caso ni secciones', () => {
    const f = setup(true, '90');
    http.expectOne('/api/demandados/90').flush({ ...person, casoId: 81 });
    f.detectChanges();
    expect(f.componentInstance.state().data).toBeNull();
    expect(f.nativeElement.textContent).toContain('pertenencia');
    http.expectNone((r) => r.url !== '/api/demandados/90');
  });
  it('rechaza una respuesta con ID de demandado distinto', () => {
    const f = setup(true, '90');
    http.expectOne('/api/demandados/90').flush({ ...person, id: 91 });
    f.detectChanges();
    expect(f.componentInstance.state().data).toBeNull();
  });
  for (const id of ['0', '-1', 'abc', '2147483648', '1.5']) {
    it('rechaza ID inválido ' + id, () => {
      const f = setup(false, id);
      expect(f.componentInstance.state().error).toContain('inválido');
      http.expectNone(() => true);
    });
  }
  it('descarta ruta de los metadatos y no crea enlaces de descarga', () => {
    const f = setup(true, '90');
    root(true);
    related(true);
    query.next(convertToParamMap({ casoId: '80', tab: 'documentos' }));
    f.detectChanges();
    expect(JSON.stringify(f.componentInstance.state().data?.documentos.data)).not.toContain('ruta');
    expect(f.nativeElement.innerHTML).not.toContain('/servidor/');
    expect(f.nativeElement.querySelector('.document-card a')).toBeNull();
    expect(f.nativeElement.textContent).toContain('0 bytes');
    expect(f.nativeElement.textContent).toContain('04/11/2026');
  });
  it('diferencia cero de null y no calcula importes', () => {
    const f = setup(true, '90');
    http
      .expectOne('/api/demandados/90')
      .flush({ ...person, capital: 0, totalCobrar: 987.65, saldoSistema: null });
    http.expectOne('/api/casos/80').flush(caso);
    related(true);
    query.next(convertToParamMap({ casoId: '80', tab: 'finanzas' }));
    f.detectChanges();
    expect(f.nativeElement.textContent.replace(/\s/g, '')).toContain('Q0.00');
    expect(f.nativeElement.textContent.replace(/\s/g, '')).toContain('Q987.65');
    expect(f.nativeElement.textContent).toContain('Desconocido');
  });
  for (const key of ['actuaciones', 'documentos', 'demandados']) {
    it('aísla el error de ' + key + ' y reintenta solo esa sección', () => {
      const f = setup();
      root();
      for (const section of ['actuaciones', 'documentos', 'demandados']) {
        const r = http.expectOne('/api/' + section + '?casoId=80');
        if (key === section) r.flush({}, { status: 500, statusText: 'Error' });
        else r.flush([]);
      }
      f.detectChanges();
      expect(f.componentInstance.state().data?.[key as 'actuaciones'].error).toBeTruthy();
      expect(f.componentInstance.state().data?.caso.id).toBe(80);
      f.componentInstance.retry.next(key);
      http.expectOne('/api/' + key + '?casoId=80').flush([]);
      expect(f.componentInstance.state().data?.[key as 'actuaciones'].error).toBe('');
      http.expectNone('/api/casos/80');
    });
  }
  for (const status of [401, 403, 404, 500]) {
    it('no sustituye HTTP ' + status + ' por datos simulados', () => {
      const f = setup();
      http.expectOne('/api/casos/80').flush({}, { status, statusText: 'Error' });
      f.detectChanges();
      expect(f.componentInstance.state().data).toBeNull();
      expect(f.nativeElement.querySelector('[role=alert]')).toBeTruthy();
    });
  }
  it('oculta datos inmediatamente al cambiar identidad y cancela peticiones tardías', () => {
    const f = setup();
    root();
    related();
    f.detectChanges();
    const session = TestBed.inject(TestSession);
    session.profile.set({ ...session.profile(), id: 999 });
    expect(f.componentInstance.state().data).toBeNull();
    f.detectChanges();
    const pending = http.expectOne('/api/casos/80');
    session.authenticated.set(false);
    expect(f.componentInstance.state().data).toBeNull();
    f.detectChanges();
    expect(pending.cancelled).toBe(true);
  });
  it('cancela al cambiar expediente, incluso con secciones pendientes', () => {
    const f = setup();
    root();
    const old = http.match((r) => r.url.startsWith('/api/'));
    params.next(convertToParamMap({ id: '81' }));
    expect(f.componentInstance.state().data).toBeNull();
    f.detectChanges();
    expect(old.every((r) => r.cancelled)).toBe(true);
    http.expectOne('/api/casos/81').flush({ ...caso, id: 81 });
    http.match((r) => r.url.startsWith('/api/')).forEach((r) => r.flush([]));
  });
  it('cancela al destruir la ficha', () => {
    const f = setup();
    const r = http.expectOne('/api/casos/80');
    f.destroy();
    expect(r.cancelled).toBe(true);
  });
  it('no consulta relaciones de otra sucursal para un operativo', () => {
    const f = setup();
    const session = TestBed.inject(TestSession);
    session.profile.set({ ...session.profile(), rol: 'Asistente', sucursalId: 2 });
    f.detectChanges();
    http
      .match('/api/casos/80')
      .filter((r) => !r.cancelled)
      .forEach((r) => r.flush(caso));
    f.detectChanges();
    expect(f.componentInstance.state().data).toBeNull();
    http.expectNone((r) => r.url === '/api/documentos');
  });
  for (const individual of [false, true]) {
    it('3G reconsulta solo actuaciones tras escritura confirmada en ficha ' + individual, () => {
      const f = setup(individual, individual ? '90' : '80');
      root(individual);
      related(individual);
      f.detectChanges();
      const page = f.componentInstance;
      page.openActuation();
      f.detectChanges();
      expect(page.editor()).toBeTruthy();
      page.actuationSaved();
      const url = '/api/actuaciones?casoId=80' + (individual ? '&demandadoId=90' : '');
      http.expectOne(url).flush([history[1], history[0]]);
      f.detectChanges();
      expect(page.state().data?.actuaciones.data?.map((a) => a.id)).toEqual([2, 1]);
      expect(page.editor()).toBeUndefined();
      expect(page.savedNotice()).toContain('guardada');
      http.expectNone(() => true);
    });
  }
  it('3G distingue guardado confirmado de fallo de refresco', () => {
    const f = setup();
    root();
    related();
    f.detectChanges();
    f.componentInstance.actuationSaved();
    http.expectOne('/api/actuaciones?casoId=80').flush({}, { status: 500, statusText: 'Error' });
    f.detectChanges();
    expect(f.nativeElement.textContent).toContain('Actuación guardada. No se pudo actualizar');
  });
  it('3G cancela consultas anteriores al refrescar para evitar respuestas tardías', () => {
    const f = setup();
    root();
    related();
    f.detectChanges();
    const p = f.componentInstance;
    p.retry.next('actuaciones');
    const old = http.expectOne('/api/actuaciones?casoId=80');
    p.actuationSaved();
    expect(old.cancelled).toBe(true);
    http.expectOne('/api/actuaciones?casoId=80').flush([history[1]]);
    f.detectChanges();
    expect(p.state().data?.actuaciones.data?.map((a) => a.id)).toEqual([2]);
  });
  it('3G mantiene el borrador al revisar historial y oculta acciones a lectores', () => {
    const f = setup();
    root();
    related();
    f.detectChanges();
    const p = f.componentInstance;
    p.openActuation();
    f.detectChanges();
    p.editor()!.form.controls.descripcion.setValue('Borrador');
    p.retry.next('actuaciones');
    http.expectOne('/api/actuaciones?casoId=80').flush([]);
    f.detectChanges();
    expect(p.editor()!.form.controls.descripcion.value).toBe('Borrador');
    const session = TestBed.inject(TestSession);
    session.profile.set({ ...session.profile(), rol: 'Auditoria' });
    expect(p.editorContext()).toBeNull();
    f.detectChanges();
    http.expectOne('/api/casos/80').flush(caso);
    related();
    f.detectChanges();
    expect(f.nativeElement.querySelector('.actuation-action')).toBeNull();
  });
  it('mantiene la pestaña en URL sin repetir HTTP', () => {
    const f = setup();
    root();
    related();
    query.next(convertToParamMap({ tab: 'actuaciones' }));
    f.detectChanges();
    expect(f.componentInstance.active()).toBe('actuaciones');
    expect(f.nativeElement.querySelector('.tabs [aria-current=page]').textContent).toContain(
      'Actuaciones',
    );
    http.expectNone(() => true);
  });
});
