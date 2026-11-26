import { HttpClient, provideHttpClient, withInterceptors } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { provideRouter, Router } from '@angular/router';
import { vi } from 'vitest';
import { Session } from './session';
import { apiErrorInterceptor, ApiError } from '../http/api-error';
import { credentialsInterceptor } from '../http/credentials-interceptor';
import { sessionInterceptor } from '../http/session-interceptor';
import { UsuarioAutenticadoDto } from '../models/auth-api';
import { permittedDestination, readRecords, writeEntity } from './permissions';
import { authGuard } from '../guards/access';
export const testUser: UsuarioAutenticadoDto = {
  id: 11,
  nombre: 'Prueba',
  correo: 'usuario@example.test',
  rolId: 1,
  rol: 'Admin',
  sucursalId: null,
};
const response = (seconds = 3600) => ({
  usuario: testUser,
  expiresAt: new Date(Date.now() + seconds * 1000).toISOString(),
  persistente: false,
});
class TestChannel {
  static instances: TestChannel[] = [];
  onmessage?: (event: { data: unknown }) => void;
  sent: unknown[] = [];
  constructor() {
    TestChannel.instances.push(this);
  }
  postMessage(value: unknown) {
    this.sent.push(value);
  }
  close() {}
}
describe('Sesion HttpOnly y recuperacion', () => {
  let http: HttpTestingController, session: Session, router: Router;
  beforeEach(() => {
    sessionStorage.clear();
    TestChannel.instances = [];
    vi.stubGlobal('BroadcastChannel', TestChannel);
    TestBed.configureTestingModule({
      providers: [
        provideRouter([]),
        provideHttpClient(
          withInterceptors([apiErrorInterceptor, credentialsInterceptor, sessionInterceptor]),
        ),
        provideHttpClientTesting(),
      ],
    });
    http = TestBed.inject(HttpTestingController);
    session = TestBed.inject(Session);
    router = TestBed.inject(Router);
    vi.spyOn(router, 'navigate').mockResolvedValue(true);
  });
  afterEach(() => {
    http.verify();
    vi.useRealTimers();
    sessionStorage.clear();
    vi.unstubAllGlobals();
  });
  function login(seconds = 3600) {
    session
      .login({ correo: testUser.correo, contrasena: 'fixture', mantenerSesion: true })
      .subscribe();
    http.expectOne('/api/auth/csrf').flush(null);
    const request = http.expectOne('/api/auth/login');
    expect(request.request.body.mantenerSesion).toBe(true);
    expect(request.request.headers.has('Authorization')).toBe(false);
    request.flush(response(seconds));
    http.expectOne('/api/auth/me').flush(response(seconds));
  }
  it('inicia anonima y recupera una sola vez para consumidores simultaneos', () => {
    expect(session.user()).toBeNull();
    let a = false,
      b = false;
    session.restore().subscribe((v) => (a = v));
    session.restore().subscribe((v) => (b = v));
    http.expectOne('/api/auth/me').flush(response());
    expect(a && b).toBe(true);
    expect(session.valid()).toBe(true);
  });
  it('login confirma me y no usa almacenamiento de credenciales', () => {
    const storage = vi.spyOn(Storage.prototype, 'setItem');
    login();
    expect(session.user()).toEqual(testUser);
    expect(storage).not.toHaveBeenCalled();
  });
  for (const seconds of [3600, 604800])
    it('expira exactamente a ' + seconds + ' segundos sin extender por actividad', () => {
      vi.useFakeTimers();
      login(seconds);
      vi.advanceTimersByTime((seconds - 1) * 1000);
      expect(session.valid()).toBe(true);
      vi.advanceTimersByTime(1000);
      expect(session.user()).toBeNull();
      expect(router.navigate).toHaveBeenCalled();
    });
  it('comprueba expiracion aunque una pestana estuviera suspendida', () => {
    vi.useFakeTimers();
    login(2);
    vi.setSystemTime(Date.now() + 3000);
    expect(session.valid()).toBe(false);
  });
  it('403 conserva identidad y 401 invalida', () => {
    login();
    const client = TestBed.inject(HttpClient);
    client.get('/api/usuarios').subscribe({ error: () => undefined });
    http.expectOne('/api/usuarios').flush({}, { status: 403, statusText: 'Forbidden' });
    expect(session.valid()).toBe(true);
    client.get('/api/usuarios').subscribe({ error: () => undefined });
    http.expectOne('/api/usuarios').flush({}, { status: 401, statusText: 'Unauthorized' });
    expect(session.user()).toBeNull();
  });
  it('respuesta 401 antigua no invalida un login posterior', () => {
    login();
    TestBed.inject(HttpClient)
      .get('/api/casos')
      .subscribe({ error: () => undefined });
    const old = http.expectOne('/api/casos');
    login();
    expect(old.cancelled).toBe(true);
    expect(session.valid()).toBe(true);
  });
  it('logout cancela recuperacion y no permite restaurar identidad tardia', () => {
    session.restore().subscribe();
    const me = http.expectOne('/api/auth/me');
    session.logout();
    expect(me.cancelled).toBe(true);
    expect(session.user()).toBeNull();
    expect(session.logoutPending()).toBe(true);
    expect(session.logoutInProgress()).toBe(true);
    session.logout();
    session.retryLogout();
    http.expectOne('/api/auth/csrf').flush(null);
    const post = http.expectOne('/api/auth/logout');
    expect(TestChannel.instances[0].sent).toEqual(['logout']);
    expect(sessionStorage.getItem('ffdl-logout-pending')).toBe('1');
    post.flush(null, { status: 204, statusText: 'No Content' });
    expect(session.logoutPending()).toBe(false);
    expect(session.logoutInProgress()).toBe(false);
    expect(TestChannel.instances[0].sent).toEqual(['logout', 'logout-complete']);
  });
  it('un login posterior cancela me pendiente y conserva la identidad nueva', () => {
    session.restore().subscribe();
    const old = http.expectOne('/api/auth/me');
    session.login({ correo: testUser.correo, contrasena: 'fixture' }).subscribe();
    expect(old.cancelled).toBe(true);
    http.expectOne('/api/auth/csrf').flush(null);
    http.expectOne('/api/auth/login').flush(response());
    http.expectOne('/api/auth/me').flush({
      ...response(),
      usuario: { ...testUser, id: 99, nombre: 'Identidad posterior' },
    });
    expect(session.user()?.id).toBe(99);
    expect(session.user()?.nombre).toBe('Identidad posterior');
  });
  it('fallo de red durante recuperacion permite reintentar sin afirmar expiracion', () => {
    session.restore().subscribe();
    http.expectOne('/api/auth/me').error(new ProgressEvent('error'));
    expect(session.connectionError()).toContain('recuperar');
    session.restore().subscribe();
    http.expectOne('/api/auth/me').flush(response());
    expect(session.valid()).toBe(true);
  });
  it('logout fallido bloquea login hasta confirmar reintento', () => {
    login();
    session.logout();
    http.expectOne('/api/auth/csrf').error(new ProgressEvent('error'));
    expect(session.logoutPending()).toBe(true);
    expect(session.user()).toBeNull();
    session
      .login({ correo: 'u@example.test', contrasena: 'fixture' })
      .subscribe({ error: () => undefined });
    http.expectNone('/api/auth/login');
    session.retryLogout();
    http.expectOne('/api/auth/csrf').flush(null);
    http.expectOne('/api/auth/logout').flush(null);
    expect(session.logoutPending()).toBe(false);
  });
  it('un cierre sin respuesta mantiene la revocación sin confirmar y permite reintentar', () => {
    vi.useFakeTimers();
    login();
    session.logout();
    http.expectOne('/api/auth/csrf').flush(null);
    const post = http.expectOne('/api/auth/logout');
    vi.advanceTimersByTime(15_000);
    expect(post.cancelled).toBe(true);
    expect(session.logoutPending()).toBe(true);
    expect(session.logoutInProgress()).toBe(false);
    expect(session.connectionError()).toContain('No se pudo confirmar el cierre');
    expect(TestChannel.instances[0].sent).not.toContain('logout-complete');
    session.retryLogout();
    expect(session.connectionError()).toBe('');
    http.expectOne('/api/auth/csrf').flush(null);
    http.expectOne('/api/auth/logout').flush(null, { status: 204, statusText: 'No Content' });
    expect(session.logoutPending()).toBe(false);
  });
  it('guard espera confirmacion del servidor', () => {
    const guard = TestBed.runInInjectionContext(() =>
      authGuard({} as never, { url: '/casos' } as never),
    );
    let result: unknown;
    (guard as import('rxjs').Observable<unknown>).subscribe((v) => (result = v));
    expect(result).toBeUndefined();
    http.expectOne('/api/auth/me').flush(response());
    expect(result).toBe(true);
  });
  it('identidad recuperada consulta solo sucursal autorizada', () => {
    session.restore().subscribe();
    http
      .expectOne('/api/auth/me')
      .flush({ ...response(), usuario: { ...testUser, rol: 'Asistente', sucursalId: 7 } });
    http.expectOne('/api/sucursales/7').flush({ id: 7, nombre: 'Autorizada' });
    expect(session.branchLabel()).toBe('Autorizada');
    expect(session.admin()).toBe(false);
  });
  it('logout recibido desde otra pestana limpia identidad y conserva marcador hasta confirmar', () => {
    login();
    const channel = TestChannel.instances[0];
    channel.onmessage?.({ data: 'logout' });
    expect(session.user()).toBeNull();
    expect(session.logoutPending()).toBe(true);
    expect(sessionStorage.getItem('ffdl-logout-pending')).toBe('1');
    channel.onmessage?.({ data: 'logout-complete' });
    expect(session.logoutPending()).toBe(false);
    expect(sessionStorage.getItem('ffdl-logout-pending')).toBeNull();
  });
  it('Jefe de operaciones conserva alcance global aunque tenga una sucursal asignada', () => {
    session.restore().subscribe();
    http.expectOne('/api/auth/me').flush({
      ...response(), usuario: { ...testUser, rol: 'Jefe de operaciones', sucursalId: 7 },
    });
    http.expectOne('/api/sucursales/7').flush({ id: 7, nombre: 'Asignada' });
    expect(session.global()).toBe(true);
    expect(session.branchLabel()).toBe('Alcance global');
    expect(session.reader()).toBe(true);
    expect(session.canWrite('casos')).toBe(false);
    expect(session.canVisit('/demandados/90?casoId=80')).toBe(true);
  });
  it('cambio de identidad en otra pestana exige nueva confirmacion y descarta recuperacion anterior', () => {
    session.restore().subscribe();
    const old = http.expectOne('/api/auth/me');
    TestChannel.instances[0].onmessage?.({ data: 'changed' });
    expect(old.cancelled).toBe(true);
    http
      .expectOne('/api/auth/me')
      .flush({ ...response(), usuario: { ...testUser, nombre: 'Actual' } });
    expect(session.user()?.nombre).toBe('Actual');
  });
});
describe('Permisos derivados del contrato backend', () => {
  for (const rol of [
    'Admin',
    'Asistente',
    'Asesor legal',
    'Gerente de sucursal',
    'Gerencia general',
    'Auditoria',
    'Jefe de operaciones',
  ]) {
    it(`respeta lectura, escritura y administración para ${rol}`, () => {
      const user = { ...testUser, rol, sucursalId: 2 };
      expect(readRecords(user)).toBe(true);
      expect(writeEntity(user, 'casos')).toBe(['Admin', 'Asistente', 'Asesor legal'].includes(rol));
      expect(permittedDestination('/usuarios', user)).toBe(rol === 'Admin');
      expect(permittedDestination('/auditoria', user)).toBe(rol === 'Admin');
      expect(permittedDestination('/roles', user)).toBe(true);
      expect(permittedDestination('/roles/1/editar', user)).toBe(rol === 'Admin');
      expect(permittedDestination('/grupos/nuevo', user)).toBe(rol === 'Admin');
    });
  }
  for (const destination of [
    'https://evil.test',
    '//evil.test',
    '/\\evil.test',
    '/%2f%2fevil.test',
    '/login',
    '/no-existe',
    '/casos;outlet=evil',
    '/casos(aux:usuarios)',
    '/casos/../usuarios',
    '/usuarios/nuevo/editar',
    '/casos\n',
  ]) {
    it(`rechaza retorno inseguro o inexistente ${JSON.stringify(destination)}`, () => {
      expect(permittedDestination(destination, testUser)).toBe(false);
    });
  }
  it('permite query y fragmento internos sin convertirlos en destinos externos', () => {
    expect(permittedDestination('/casos/1?tab=actuaciones#historial', testUser)).toBe(true);
    expect(permittedDestination('/casos?returnUrl=https://evil.test', testUser)).toBe(true);
  });
});
