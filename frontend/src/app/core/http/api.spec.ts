import {
  HttpClient,
  HttpErrorResponse,
  provideHttpClient,
  withInterceptors,
} from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { API_BASE_URL, apiUrl, isApiRequest } from './api-config';
import { ApiError, apiErrorInterceptor, isUncertainWrite } from './api-error';
import { credentialsInterceptor } from './credentials-interceptor';
import { AuthApi } from '../services/auth-api';
import { environment } from '../../../environments/environment';
describe('Infraestructura API con cookies', () => {
  let http: HttpTestingController;
  beforeEach(() => {
    TestBed.configureTestingModule({
      providers: [
        provideHttpClient(withInterceptors([apiErrorInterceptor, credentialsInterceptor])),
        provideHttpClientTesting(),
      ],
    });
    http = TestBed.inject(HttpTestingController);
  });
  afterEach(() => http.verify());
  it('normaliza URL y entorno', () => {
    expect(TestBed.inject(API_BASE_URL)).toBe(environment.apiBaseUrl);
    expect(apiUrl('/api/', '/auth/me')).toBe('/api/auth/me');
  });
  it('inicializa CSRF antes de login y envia cookies sin Bearer', () => {
    TestBed.inject(AuthApi)
      .login({ correo: 'fixture@example.test', contrasena: 'fixture', mantenerSesion: true })
      .subscribe();
    http.expectOne('/api/auth/csrf').flush(null);
    const request = http.expectOne('/api/auth/login');
    expect(request.request.withCredentials).toBe(true);
    expect(request.request.headers.has('Authorization')).toBe(false);
    expect(request.request.body.mantenerSesion).toBe(true);
    request.flush({});
  });
  it('envia el token CSRF de la cookie independiente en escrituras', () => {
    document.cookie = 'XSRF-TOKEN=fixture-xsrf; Path=/';
    TestBed.inject(HttpClient).post('/api/casos', {}).subscribe();
    const request = http.expectOne('/api/casos');
    expect(request.request.headers.get('X-XSRF-TOKEN')).toBe('fixture-xsrf');
    request.flush({});
    document.cookie = 'XSRF-TOKEN=; Max-Age=0; Path=/';
  });
  for (const url of ['https://externo.example/api/me', '/api-ajena/me', '/assets/config.json'])
    it('no adjunta credenciales a ' + url, () => {
      TestBed.inject(HttpClient).get(url).subscribe();
      const request = http.expectOne(url);
      expect(request.request.withCredentials).toBe(false);
      request.flush({});
    });
  for (const status of [400, 401, 403, 404, 409, 500, 502]) {
    it(`propaga ${status} sin reintentar escrituras ni modificar sus datos`, () => {
      const body = { version: 2, nombre: 'Cambios pendientes' };
      let failure: unknown;
      TestBed.inject(HttpClient)
        .put('/api/grupos/1', body)
        .subscribe({ error: (e) => (failure = e) });
      const req = http.expectOne('/api/grupos/1');
      const payload = { status, error: 'Respuesta de prueba' };
      req.flush(payload, { status, statusText: 'Error' });
      expect(failure).toBeInstanceOf(ApiError);
      expect((failure as ApiError).status).toBe(status);
      expect((failure as ApiError).message).toBe('Respuesta de prueba');
      expect((failure as ApiError).response.error).toEqual(payload);
      expect(isUncertainWrite(failure)).toBe(status >= 500);
      expect(body).toEqual({ version: 2, nombre: 'Cambios pendientes' });
      http.expectNone('/api/grupos/1');
    });
  }

  it('distingue un fallo de transporte y conserva la causa', () => {
    let failure: unknown;
    TestBed.inject(AuthApi)
      .me()
      .subscribe({ error: (e) => (failure = e) });
    http.expectOne('/api/auth/me').error(new ProgressEvent('error'));
    expect(failure).toBeInstanceOf(ApiError);
    expect((failure as ApiError).status).toBe(0);
    expect((failure as ApiError).response).toBeInstanceOf(HttpErrorResponse);
    expect(isUncertainWrite(failure)).toBe(true);
  });

  it('trata como incierta una escritura sin una respuesta interpretable', () => {
    const failure = new ApiError(new HttpErrorResponse({ status: 201, error: new SyntaxError() }));
    expect(isUncertainWrite(failure)).toBe(true);
    expect(isUncertainWrite(new Error('Sin resultado HTTP'))).toBe(true);
  });

  it('no transforma errores ajenos a la API', () => {
    let failure: unknown;
    TestBed.inject(HttpClient)
      .get('/assets/test')
      .subscribe({ error: (e) => (failure = e) });
    http.expectOne('/assets/test').flush({}, { status: 404, statusText: 'Not found' });
    expect(failure).toBeInstanceOf(HttpErrorResponse);
  });

  it('comprueba origen y límite de ruta para una API absoluta', () => {
    expect(isApiRequest('https://api.example.test/api/me', 'https://api.example.test/api')).toBe(
      true,
    );
    expect(
      isApiRequest('https://api.example.test.evil/api/me', 'https://api.example.test/api'),
    ).toBe(false);
    expect(isApiRequest('https://api.example.test/api2', 'https://api.example.test/api')).toBe(
      false,
    );
  });
});
