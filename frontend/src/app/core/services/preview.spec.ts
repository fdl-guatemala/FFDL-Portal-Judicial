import { HttpClient, provideHttpClient, withInterceptors } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { provideRouter, Router } from '@angular/router';
import { vi } from 'vitest';
import { Session } from './session';
import { sessionInterceptor } from '../http/session-interceptor';
import { LoginResponse, VistaPrevia } from '../models/auth-api';

class Channel {
  static current: Channel;
  onmessage?: (event: { data: unknown }) => void;
  sent: unknown[] = [];
  constructor() {
    Channel.current = this;
  }
  postMessage(value: unknown) {
    this.sent.push(value);
  }
  close() {}
}
const vista = (rol: string, sucursalId: number | null, revision = 'r1'): VistaPrevia => ({
  disponible: true,
  activa: true,
  rolId: 2,
  rol,
  sucursalId,
  revision,
});
const response = (preview?: VistaPrevia): LoginResponse => ({
  usuario: {
    id: 7,
    nombre: 'Admin original',
    correo: 'admin@example.test',
    rolId: 1,
    rol: 'Admin',
    sucursalId: null,
  },
  expiresAt: new Date(Date.now() + 3600000).toISOString(),
  persistente: false,
  vistaPrevia: preview ?? {
    disponible: true,
    activa: false,
    rolId: null,
    rol: null,
    sucursalId: null,
    revision: '0',
  },
});
describe('Vista previa real de permisos', () => {
  let http: HttpTestingController, session: Session, router: Router;
  beforeEach(() => {
    sessionStorage.clear();
    vi.stubGlobal('BroadcastChannel', Channel);
    TestBed.configureTestingModule({
      providers: [
        provideRouter([]),
        provideHttpClient(withInterceptors([sessionInterceptor])),
        provideHttpClientTesting(),
      ],
    });
    http = TestBed.inject(HttpTestingController);
    session = TestBed.inject(Session);
    router = TestBed.inject(Router);
    vi.spyOn(router, 'navigateByUrl').mockResolvedValue(true);
  });
  afterEach(() => {
    http.verify();
    vi.unstubAllGlobals();
  });
  function restore(preview?: VistaPrevia) {
    session.restore().subscribe();
    http.expectOne('/api/auth/me').flush(response(preview));
    if (preview?.sucursalId != null)
      http.expectOne('/api/sucursales/' + preview.sucursalId).flush({
        id: preview.sucursalId,
        codigo: 'S' + preview.sucursalId,
        nombre: 'Sucursal ' + preview.sucursalId,
      });
  }
  for (const rol of [
    'Admin',
    'Asistente',
    'Asesor legal',
    'Gerente de sucursal',
    'Gerencia general',
    'Auditoria',
    'Jefe de operaciones',
  ]) {
    it(`recarga ${rol} desde me, conserva al Admin y nunca permite escritura`, () => {
      const global = ['Admin', 'Gerencia general', 'Auditoria', 'Jefe de operaciones'].includes(
        rol,
      );
      restore(vista(rol, global ? null : 160));
      expect(session.user()?.rol).toBe('Admin');
      expect(session.profile().rol).toBe(rol);
      expect(session.global()).toBe(global);
      expect(session.canWrite('casos')).toBe(false);
      for (const catalog of ['oficiales', 'tipos-juicio', 'tipos-garantia'] as const) {
        expect(session.canVisit('/' + catalog)).toBe(true);
        expect(session.canVisit('/' + catalog + '/8/editar')).toBe(false);
        expect(session.canVisit('/' + catalog + '/nuevo')).toBe(false);
        expect(session.canWrite(catalog)).toBe(false);
      }
      expect(session.editor()).toBe(false);
      expect(session.canVisit('/casos/nuevo')).toBe(false);
      expect(session.canVisit('/casos/registrados/3')).toBe(true);
      expect(session.canVisit('/demandados/90?casoId=3#general')).toBe(true);
      expect(session.canVisit('/demandados/90/editar')).toBe(false);
      expect(session.canVisit('/usuarios')).toBe(false); // pantalla pendiente, no muestra mocks
      expect(session.branchLabel()).toBe(global ? 'Alcance global' : 'Sucursal 160');
    });
  }
  it('cancela consultas anteriores, confirma me y renueva la revision al cambiar', async () => {
    restore();
    TestBed.inject(HttpClient).get('/api/casos').subscribe();
    const old = http.expectOne('/api/casos');
    let done = false;
    session.changePreview({ rolId: 2, sucursalId: 160 }).subscribe(() => (done = true));
    await Promise.resolve();
    await Promise.resolve();
    expect(old.cancelled).toBe(true);
    expect(session.contextChanging()).toBe(true);
    http.expectOne('/api/auth/csrf').flush(null);
    const change = http.expectOne('/api/auth/preview/switch');
    expect(change.request.headers.get('X-FFDL-Context')).toBe('0');
    change.flush(null);
    expect(session.user()).toBeNull();
    http.expectOne('/api/auth/me').flush(response(vista('Asistente', 160)));
    http.expectOne('/api/sucursales/160').flush({ id: 160, codigo: '160', nombre: 'Sucursal 160' });
    expect(done).toBe(true);
    expect(session.contextChanging()).toBe(false);
    expect(Channel.current.sent).toContain('preview-changed');
    TestBed.inject(HttpClient).get('/api/casos').subscribe();
    const query = http.expectOne('/api/casos');
    expect(query.request.headers.get('X-FFDL-Context')).toBe('r1');
    query.flush([]);
  });
  it('no cambia el servidor si canDeactivate cancela la salida', async () => {
    restore();
    vi.mocked(router.navigateByUrl).mockResolvedValueOnce(false);
    session.changePreview({ rolId: 2, sucursalId: 160 }).subscribe({ error: () => undefined });
    await Promise.resolve();
    await Promise.resolve();
    http.expectNone('/api/auth/preview/switch');
    expect(session.user()?.rol).toBe('Admin');
    expect(session.contextChanging()).toBe(false);
  });
  it('permite cambiar desde dashboard aunque Angular omita navegar a la misma URL', () => {
    restore();
    vi.spyOn(router, 'url', 'get').mockReturnValue('/dashboard');
    vi.mocked(router.navigateByUrl).mockResolvedValue(false);
    session.changePreview({ rolId: 1, sucursalId: null }).subscribe();
    http.expectOne('/api/auth/csrf').flush(null);
    http.expectOne('/api/auth/preview/switch').flush(null);
    http.expectOne('/api/auth/me').flush(response(vista('Admin', null)));
    expect(session.readOnly()).toBe(true);
    expect(router.navigateByUrl).not.toHaveBeenCalled();
  });
  it('vuelve al Admin mediante exit y me sin ampliar la sesion', async () => {
    restore(vista('Auditoria', null));
    session.changePreview(null).subscribe();
    await Promise.resolve();
    await Promise.resolve();
    http.expectOne('/api/auth/csrf').flush(null);
    const exit = http.expectOne('/api/auth/preview/exit');
    expect(exit.request.headers.get('X-FFDL-Context')).toBe('r1');
    exit.flush(null);
    http.expectOne('/api/auth/me').flush(response());
    expect(session.readOnly()).toBe(false);
    expect(session.profile().rol).toBe('Admin');
  });
  it('otra pestana descarta datos y vuelve a consultar la identidad efectiva', () => {
    restore(vista('Asistente', 1));
    TestBed.inject(HttpClient).get('/api/casos').subscribe();
    const old = http.expectOne('/api/casos');
    Channel.current.onmessage?.({ data: 'preview-changed' });
    expect(old.cancelled).toBe(true);
    expect(session.user()).toBeNull();
    http.expectOne('/api/auth/me').flush(response(vista('Asistente', 160, 'r2')));
    http.expectOne('/api/sucursales/160').flush({ id: 160, nombre: 'Sucursal 160', codigo: '160' });
    expect(session.profile().sucursalId).toBe(160);
    expect(session.contextChanging()).toBe(false);
  });
  it('un 409 de contexto obliga a recuperar me y no reutiliza datos previos', () => {
    restore(vista('Auditoria', null));
    TestBed.inject(HttpClient)
      .get('/api/casos')
      .subscribe({ error: () => undefined });
    http
      .expectOne('/api/casos')
      .flush({ code: 'PREVIEW_CONTEXT_CHANGED' }, { status: 409, statusText: 'Conflict' });
    http.expectOne('/api/auth/me').flush(response());
    expect(session.readOnly()).toBe(false);
    expect(session.profile().rol).toBe('Admin');
  });
});
