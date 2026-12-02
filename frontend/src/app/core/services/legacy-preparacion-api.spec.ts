import { HttpErrorResponse, provideHttpClient, withInterceptors } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { Subject } from 'rxjs';
import { ApiError, apiErrorInterceptor } from '../http/api-error';
import { credentialsInterceptor } from '../http/credentials-interceptor';
import { LegacyPreparacionApi, mensajePreparacion } from './legacy-preparacion-api';
import { LEGACY_PREPARATION_ENABLED } from './legacy-preview-pilot';
import { Session } from './session';

const vista = '00000000-0000-0000-0000-000000000001';
const id = '00000000-0000-0000-0000-000000000002';
const url = '/api/legacy/preparaciones';

describe('LegacyPreparacionApi', () => {
  let http: HttpTestingController;
  let context: Subject<void>;
  let allowed: boolean;

  function setup(enabled?: boolean) {
    context = new Subject();
    allowed = true;
    TestBed.configureTestingModule({
      providers: [
        provideHttpClient(withInterceptors([apiErrorInterceptor, credentialsInterceptor])),
        provideHttpClientTesting(),
        { provide: Session, useValue: { canVisit: () => allowed, contextChanges: context } },
        ...(enabled === undefined
          ? []
          : [{ provide: LEGACY_PREPARATION_ENABLED, useValue: enabled }]),
      ],
    });
    http = TestBed.inject(HttpTestingController);
    return TestBed.inject(LegacyPreparacionApi);
  }

  afterEach(() => {
    http?.verify();
    document.cookie = 'XSRF-TOKEN=; Max-Age=0; Path=/';
  });

  it('el indicador habitual impide llamadas incluso si la sesión autoriza la ruta', () => {
    const error = vi.fn();
    setup().guardar(vista).subscribe({ error });
    expect(error).toHaveBeenCalled();
    http.expectNone(() => true);
  });

  it('el laboratorio exige permiso de sesión para listas, detalle y guardado', () => {
    const api = setup(true);
    allowed = false;
    const error = vi.fn();
    api.listar(0, 50).subscribe({ error });
    api.consultar(id).subscribe({ error });
    api.guardar(vista).subscribe({ error });
    expect(error).toHaveBeenCalledTimes(3);
    http.expectNone(() => true);
  });

  it.each([201, 200])(
    'envía CSRF y solo el UUID, distingue %i e ignora Location arbitrario',
    (status) => {
      const result = vi.fn();
      setup(true).guardar(vista).subscribe(result);
      http.expectNone(url);
      document.cookie = 'XSRF-TOKEN=sintetico; Path=/';
      http.expectOne('/api/auth/csrf').flush(null);
      const post = http.expectOne({ method: 'POST', url });
      expect(post.request.body).toEqual({ vistaId: vista });
      expect(post.request.headers.get('X-XSRF-TOKEN')).toBe('sintetico');
      expect(post.request.withCredentials).toBe(true);
      expect(post.request.cache).toBe('no-store');
      post.flush(
        { loteId: id, analisisId: 1, nuevo: status === 201 },
        {
          status,
          statusText: 'OK',
          headers: { Location: 'https://externo.invalid/privado' },
        },
      );
      expect(result).toHaveBeenCalledWith({ id, creado: status === 201, analisisId: 1 });
    },
  );

  it('una respuesta inválida nunca se convierte en confirmación de guardado', () => {
    const result = vi.fn();
    const error = vi.fn();
    setup(true).guardar(vista).subscribe({ next: result, error });
    http.expectOne('/api/auth/csrf').flush(null);
    http
      .expectOne(url)
      .flush({ loteId: '../casos', nuevo: true }, { status: 201, statusText: 'Created' });
    expect(result).not.toHaveBeenCalled();
    expect(error).toHaveBeenCalled();
  });

  it('cancela hasta el paso de CSRF cuando cambia la sesión', () => {
    setup(true).guardar(vista).subscribe();
    const request = http.expectOne('/api/auth/csrf');
    context.next();
    expect(request.cancelled).toBe(true);
    http.expectNone(url);
  });

  it('consulta una página del servidor y descarta el análisis de un lote vencido', () => {
    const api = setup(true);
    const result = vi.fn();
    api.listar(2, 25).subscribe(result);
    const request = http.expectOne(url + '?page=2&size=25');
    expect(request.request.cache).toBe('no-store');
    request.flush({ lotes: [], page: 2, size: 25, total: 100 });
    expect(result).toHaveBeenCalledWith({ lotes: [], page: 2, size: 25, total: 100 });
    api.consultar(id).subscribe(result);
    http.expectOne(url + '/' + id).flush({
      id,
      fuente: 'EXCEL',
      creadoEn: '2026-08-01T00:00:00Z',
      retenerHasta: '2026-11-01T00:00:00Z',
      estado: 'EXPIRADO',
      analisis: { numero: 1 },
      nombreOriginal: 'dato sintético',
    });
    expect(result.mock.lastCall?.[0]).not.toHaveProperty('analisis');
    expect(result.mock.lastCall?.[0]).not.toHaveProperty('nombreOriginal');
  });

  it.each([
    [401, 'sesión'],
    [403, 'denegada'],
    [404, 'vista previa'],
    [409, 'conflicto'],
    [422, 'estructura'],
    [503, 'temporalmente'],
  ])('presenta un mensaje controlado para HTTP %i', (status, expected) => {
    const api = setup(true);
    const result = vi.fn();
    api
      .guardar(vista)
      .subscribe({ error: (error: unknown) => result(mensajePreparacion(error, 'guardar')) });
    http.expectOne('/api/auth/csrf').flush(null);
    http
      .expectOne(url)
      .flush({ error: 'valor interno que no se presenta' }, { status, statusText: 'Error' });
    expect(result.mock.lastCall?.[0]).toContain(expected);
    expect(result.mock.lastCall?.[0]).not.toContain('valor interno');
  });

  it('diferencia 404 de listado, 404 de recurso y una respuesta de guardado perdida', () => {
    const unavailable = new ApiError(new HttpErrorResponse({ status: 404 }));
    expect(mensajePreparacion(unavailable, 'listar')).toContain('entorno');
    expect(mensajePreparacion(unavailable, 'consultar')).toBe('El lote no está disponible.');
    const lost = new ApiError(new HttpErrorResponse({ status: 0 }));
    expect(mensajePreparacion(lost, 'guardar')).toContain('misma vista previa');
  });
});
