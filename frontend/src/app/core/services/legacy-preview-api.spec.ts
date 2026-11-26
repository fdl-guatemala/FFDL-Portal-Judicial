import { provideHttpClient, withInterceptors } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { ApiError, apiErrorInterceptor } from '../http/api-error';
import { credentialsInterceptor } from '../http/credentials-interceptor';
import { LegacyPreviewApi } from './legacy-preview-api';

describe('LegacyPreviewApi', () => {
  const endpoint = '/api/legacy/previews';
  let api: LegacyPreviewApi;
  let http: HttpTestingController;

  beforeEach(() => {
    TestBed.configureTestingModule({
      providers: [
        provideHttpClient(withInterceptors([apiErrorInterceptor, credentialsInterceptor])),
        provideHttpClientTesting(),
      ],
    });
    api = TestBed.inject(LegacyPreviewApi);
    http = TestBed.inject(HttpTestingController);
  });

  afterEach(() => {
    http.verify();
    document.cookie = 'XSRF-TOKEN=; Max-Age=0; Path=/';
  });

  it('espera CSRF y envía un multipart autenticado, incluso si el 201 trae fileValid=false', () => {
    const file = new File(['xlsx sintético'], 'prueba.xlsx');
    let valid: boolean | undefined;
    api.analyze(file).subscribe((summary) => (valid = summary.fileValid));
    http.expectNone(endpoint);
    const csrf = http.expectOne('/api/auth/csrf');
    expect(csrf.request.withCredentials).toBe(true);
    document.cookie = 'XSRF-TOKEN=legacy-xsrf; Path=/';
    csrf.flush(null, { status: 204, statusText: 'No Content' });
    const post = http.expectOne({ method: 'POST', url: endpoint });
    expect(post.request.withCredentials).toBe(true);
    expect(post.request.headers.get('X-XSRF-TOKEN')).toBe('legacy-xsrf');
    expect(post.request.headers.has('Content-Type')).toBe(false);
    expect(post.request.body).toBeInstanceOf(FormData);
    expect(post.request.body.get('file')).toBe(file);
    post.flush(
      { fileValid: false, fileIssues: [{ row: 0, code: 'EMPTY_FILE' }] },
      {
        status: 201,
        statusText: 'Created',
      },
    );
    expect(valid).toBe(false);
  });

  it('consulta resumen y página con filtros combinados', () => {
    api.summary('lote').subscribe();
    http.expectOne({ method: 'GET', url: endpoint + '/lote' }).flush({});
    api
      .operations('lote', 2, 100, {
        validation: 'INVALID',
        review: 'BLOCKED',
        block: 'AMBIGUOUS_OPERATION',
      })
      .subscribe();
    const request = http.expectOne((req) => req.url === endpoint + '/lote/operations');
    expect(request.request.params.toString()).toBe(
      'page=2&size=100&validation=INVALID&review=BLOCKED&block=AMBIGUOUS_OPERATION',
    );
    request.flush({ page: 2, size: 100, total: 0, operations: [] });
  });

  it('propaga el error de carga sin repetir el POST', () => {
    let error: unknown;
    api
      .analyze(new File(['fixture'], 'prueba.xlsx'))
      .subscribe({ error: (value) => (error = value) });
    http.expectOne('/api/auth/csrf').flush(null);
    http.expectOne(endpoint).flush(
      { error: 'Capacidad temporal agotada' },
      {
        status: 503,
        statusText: 'Unavailable',
      },
    );
    expect(error).toBeInstanceOf(ApiError);
    expect((error as ApiError).status).toBe(503);
    http.expectNone(endpoint);
  });
});
