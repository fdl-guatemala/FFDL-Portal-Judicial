import { of } from 'rxjs';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { provideHttpClient, withInterceptors } from '@angular/common/http';
import { TestBed } from '@angular/core/testing';
import { provideRouter, ActivatedRoute, convertToParamMap, Router } from '@angular/router';
import { RouterTestingHarness } from '@angular/router/testing';
import { BehaviorSubject } from 'rxjs';
import { RegistroApi } from './registro-api';
import { RegistroCatalogos } from './registro-catalogos';
import { apiErrorInterceptor } from '../http/api-error';
import { Registrado } from '../../features/casos/registro/registrado';
import { registrationFixture } from '../../features/casos/registro/registro.testing';
import { Session } from './session';
import { TestSession } from './session.testing';
import { routes } from '../../app.routes';
import { permittedDestination } from './permissions';

describe('Consulta real del registro y catálogos', () => {
  let http: HttpTestingController;
  beforeEach(() => {
    TestBed.configureTestingModule({
      providers: [
        provideRouter(routes),
        { provide: Session, useExisting: TestSession },
        provideHttpClient(withInterceptors([apiErrorInterceptor])),
        provideHttpClientTesting(),
      ],
    });
    http = TestBed.inject(HttpTestingController);
  });
  afterEach(() => http.verify());
  it('consulta caso y demandados por casoId sin consultas a grupos si no hay grupo', () => {
    let result: unknown;
    TestBed.inject(RegistroApi)
      .get(80)
      .subscribe((data) => (result = data));
    http.expectOne('/api/casos/80').flush(registrationFixture.caso);
    const people = http.expectOne('/api/demandados?casoId=80');
    expect(people.request.method).toBe('GET');
    people.flush(registrationFixture.demandados);
    expect(result).toEqual(registrationFixture);
    http.expectNone('/api/grupos');
  });
  it('consulta el grupo exclusivamente según la relación devuelta por el caso', () => {
    let groupId: number | undefined;
    TestBed.inject(RegistroApi)
      .get(80)
      .subscribe((data) => (groupId = data.grupo?.id));
    http.expectOne('/api/casos/80').flush({ ...registrationFixture.caso, grupoId: 9 });
    http.expectOne('/api/grupos/9').flush({ id: 9, codigo: 'G', nombre: 'Grupo real', version: 3 });
    http.expectOne('/api/demandados?casoId=80').flush(registrationFixture.demandados);
    expect(groupId).toBe(9);
  });
  for (const status of [400, 403, 404, 409, 500]) {
    it(`propaga ${status} sin sustituir el caso por un mock`, () => {
      let failed = false;
      TestBed.inject(RegistroApi)
        .get(1)
        .subscribe({ error: () => (failed = true) });
      http.expectOne('/api/casos/1').flush({}, { status, statusText: 'Error' });
      expect(failed).toBe(true);
      http.expectNone('/api/demandados?casoId=1');
    });
  }
  it('carga catálogos reales con las mayúsculas de sus rutas y sucursales de Admin', () => {
    let loaded = false;
    TestBed.inject(RegistroCatalogos)
      .load(true, null)
      .subscribe(() => (loaded = true));
    for (const endpoint of [
      'sucursales',
      'estados',
      'tiposGarantia',
      'tiposJuicio',
      'oficiales',
      'juzgados',
    ]) {
      http.expectOne(`/api/${endpoint}`).flush([]);
    }
    expect(loaded).toBe(true);
  });
  it('consulta únicamente la sucursal propia para un usuario operativo', () => {
    TestBed.inject(RegistroCatalogos).load(false, 2).subscribe();
    http.expectOne('/api/sucursales/2').flush({ id: 2, nombre: 'Sucursal propia', codigo: 'PR' });
    for (const endpoint of ['estados', 'tiposGarantia', 'tiposJuicio', 'oficiales', 'juzgados'])
      http.expectOne(`/api/${endpoint}`).flush([]);
    http.expectNone('/api/sucursales');
  });
  it('la ruta diferenciada exige autenticación y permite retorno interno seguro', async () => {
    TestBed.inject(TestSession).authenticated.set(false);
    const harness = await RouterTestingHarness.create();
    await harness.navigateByUrl('/casos/registrados/80');
    const router = TestBed.inject(Router);
    expect(router.url.startsWith('/login?')).toBe(true);
    expect(router.parseUrl(router.url).queryParams['returnUrl']).toBe('/casos/registrados/80');
    expect(
      permittedDestination('/casos/registrados/80', {
        id: 1,
        nombre: '',
        rol: 'Admin',
        sucursalId: null,
      }),
    ).toBe(true);
    expect(
      permittedDestination('/casos/registrados/80/editar', {
        id: 1,
        nombre: '',
        rol: 'Admin',
        sucursalId: null,
      }),
    ).toBe(true);
    expect(
      permittedDestination('/casos/registrados/80', {
        id: 1,
        nombre: '',
        rol: 'Asistente',
        sucursalId: null,
      }),
    ).toBe(false);
  });
});

describe('Vista independiente de expediente registrado', () => {
  let http: HttpTestingController;
  let params: BehaviorSubject<ReturnType<typeof convertToParamMap>>;
  beforeEach(() => {
    params = new BehaviorSubject(convertToParamMap({ id: '80' }));
    TestBed.configureTestingModule({
      providers: [
        provideRouter([]),
        {
          provide: ActivatedRoute,
          useValue: {
            paramMap: params,
            queryParamMap: of(convertToParamMap({})),
            snapshot: { data: {}, paramMap: params.value, queryParamMap: convertToParamMap({}) },
          },
        },
        { provide: Session, useExisting: TestSession },
        { provide: RegistroCatalogos, useValue: { load: () => of({}) } },
        provideHttpClient(withInterceptors([apiErrorInterceptor])),
        provideHttpClientTesting(),
      ],
    });
    http = TestBed.inject(HttpTestingController);
  });
  afterEach(() => http.verify());
  it('abre directamente sin depender del estado del registro y conserva resultados históricos desconocidos', () => {
    const fixture = TestBed.createComponent(Registrado);
    fixture.detectChanges();
    http.expectOne('/api/casos/80').flush(registrationFixture.caso);
    http.expectOne('/api/actuaciones?casoId=80').flush([]);
    http.expectOne('/api/documentos?casoId=80').flush([]);
    http.expectOne('/api/demandados?casoId=80').flush([
      {
        ...registrationFixture.demandados[0],
        saldoSistema: null,
        costasProcesales: null,
        totalCobrar: null,
      },
    ]);
    fixture.detectChanges();
    const root = fixture.nativeElement as HTMLElement;
    expect(root.textContent).toContain('Persona real');
    expect(root.textContent).toContain('Desconocido');
    expect(root.querySelector('input, select, textarea')).toBeNull();
    expect(root.querySelector('a[href="/casos/registrados/80/editar"]')).toBeTruthy();
    expect(root.textContent).not.toContain('Persona de ejemplo');
  });
  it('una consulta fallida borra el resultado anterior y no presenta el mock con el mismo ID', () => {
    const fixture = TestBed.createComponent(Registrado);
    fixture.detectChanges();
    http.expectOne('/api/casos/80').flush(registrationFixture.caso);
    http.expectOne('/api/actuaciones?casoId=80').flush([]);
    http.expectOne('/api/documentos?casoId=80').flush([]);
    http.expectOne('/api/demandados?casoId=80').flush(registrationFixture.demandados);
    fixture.detectChanges();
    params.next(convertToParamMap({ id: '1' }));
    fixture.detectChanges();
    expect(fixture.componentInstance.state().data).toBeNull();
    http.expectOne('/api/casos/1').flush({}, { status: 404, statusText: 'Not found' });
    fixture.detectChanges();
    expect((fixture.nativeElement as HTMLElement).textContent).not.toContain('Persona real');
    expect((fixture.nativeElement as HTMLElement).textContent).not.toContain('Persona de ejemplo');
    expect((fixture.nativeElement as HTMLElement).querySelector('[role="alert"]')).toBeTruthy();
  });
  it('presenta fallo de conexión y solo reintenta una lectura por acción explícita', () => {
    const fixture = TestBed.createComponent(Registrado);
    fixture.detectChanges();
    http.expectOne('/api/casos/80').error(new ProgressEvent('error'));
    fixture.detectChanges();
    expect(fixture.componentInstance.state().data).toBeNull();
    http.expectNone('/api/casos/80');
    fixture.componentInstance.retry.next('ficha');
    http.expectOne('/api/casos/80').flush({}, { status: 403, statusText: 'Forbidden' });
    expect(fixture.componentInstance.state().error).toContain('permiso');
  });
  it('rechaza identificadores inválidos antes de consultar', () => {
    params.next(convertToParamMap({ id: 'abc' }));
    const fixture = TestBed.createComponent(Registrado);
    fixture.detectChanges();
    expect(fixture.componentInstance.state().error).toContain('inválido');
    http.expectNone('/api/casos/NaN');
  });
});
