import { provideHttpClient, withInterceptors } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { Router, provideRouter } from '@angular/router';
import { RouterTestingHarness } from '@angular/router/testing';
import { routes } from '../../app.routes';
import { Login } from './login';
import { Session } from '../../core/services/session';
import { credentialsInterceptor } from '../../core/http/credentials-interceptor';
import { apiErrorInterceptor } from '../../core/http/api-error';
import { sessionInterceptor } from '../../core/http/session-interceptor';
import { Sidebar } from '../../components/sidebar/sidebar';
import { Navbar } from '../../components/navbar/navbar';
import { App } from '../../app';

describe('Login, rutas privadas y navegación', () => {
  let http: HttpTestingController;
  const admin = {
    id: 10,
    nombre: 'Identidad real de prueba',
    correo: 'fixture@example.test',
    rol: 'Admin',
    rolId: 1,
    sucursalId: null as number | null,
  };

  beforeEach(() => {
    TestBed.configureTestingModule({
      providers: [
        provideRouter(routes),
        {
          provide: CasosConsultaApi,
          useValue: {
            load: () =>
              of({
                casos: [],
                demandados: [],
                grupos: [],
                catalogos: {
                  sucursalId: [],
                  estadoId: [],
                  tipoGarantiaId: [],
                  tipoJuicioId: [],
                  oficialId: [],
                },
              }),
          },
        },
        provideHttpClient(
          withInterceptors([apiErrorInterceptor, credentialsInterceptor, sessionInterceptor]),
        ),
        provideHttpClientTesting(),
      ],
    });
    http = TestBed.inject(HttpTestingController);
    TestBed.inject(Session).restore().subscribe();
    http.expectOne('/api/auth/me').flush({}, { status: 401, statusText: 'Unauthorized' });
  });
  afterEach(() => http.verify());

  function flushLogin(user = admin) {
    http.expectOne('/api/auth/csrf').flush(null);
    http
      .expectOne('/api/auth/login')
      .flush({
        expiresAt: new Date(Date.now() + 3600000).toISOString(),
        persistente: false,
        usuario: admin,
      });
    http
      .expectOne('/api/auth/me')
      .flush({
        usuario: user,
        expiresAt: new Date(Date.now() + 3600000).toISOString(),
        persistente: false,
      });
    if (user.sucursalId !== null)
      http
        .expectOne(`/api/sucursales/${user.sucursalId}`)
        .flush({ id: user.sucursalId, codigo: 'PR', nombre: 'Sucursal autorizada' });
  }
  function authenticate(user = admin) {
    TestBed.inject(Session).login({ correo: user.correo, contrasena: 'solo-fixture' }).subscribe();
    flushLogin(user);
  }

  it('redirige un acceso privado al login y conserva el destino interno', async () => {
    const harness = await RouterTestingHarness.create();
    await harness.navigateByUrl('/casos/1');
    const router = TestBed.inject(Router);
    expect(router.url.startsWith('/login?')).toBe(true);
    expect(router.parseUrl(router.url).queryParams['returnUrl']).toBe('/casos/1');
    expect(harness.routeNativeElement?.querySelector('h1')?.textContent).toBe('Bienvenido');
  });

  it('valida campos y conserva la opción de sesión deshabilitada con explicación', async () => {
    const harness = await RouterTestingHarness.create();
    const login = await harness.navigateByUrl('/login', Login);
    login.submit();
    expect(login.form.invalid).toBe(true);
    expect(login.error()).toContain('Revise');
    login.form.patchValue({ correo: 'no-es-correo', contrasena: 'fixture' });
    login.submit();
    http.expectNone('/api/auth/login');
    const root = harness.routeNativeElement!;
    expect(root.querySelector<HTMLInputElement>('input[type="checkbox"]')?.disabled).toBe(false);
    expect(root.textContent).not.toContain('Opci?n no disponible');
    expect(root.querySelector('input[type="password"]')?.getAttribute('autocomplete')).toBe(
      'current-password',
    );
    expect(root.textContent).not.toContain('demostración');
  });

  it('informa el 401 de me aunque se reutilice la pantalla de login', async () => {
    const harness = await RouterTestingHarness.create();
    const login = await harness.navigateByUrl('/login', Login);
    login.form.patchValue({ correo: admin.correo, contrasena: 'fixture' });
    login.submit();
    http.expectOne('/api/auth/csrf').flush(null);
    http
      .expectOne('/api/auth/login')
      .flush({
        expiresAt: new Date(Date.now() + 3600000).toISOString(),
        persistente: false,
        usuario: admin,
      });
    http.expectOne('/api/auth/me').flush({}, { status: 401, statusText: 'Unauthorized' });
    await harness.fixture.whenStable();
    harness.detectChanges();
    expect(login.loading()).toBe(false);
    expect(login.error()).not.toBe('');
    expect(TestBed.inject(Session).user()).toBeNull();
  });

  it('muestra carga, impide duplicados y navega al destino permitido tras me', async () => {
    const harness = await RouterTestingHarness.create();
    const login = await harness.navigateByUrl('/login?returnUrl=%2Fcasos%2F1', Login);
    login.form.patchValue({ correo: admin.correo, contrasena: 'solo-fixture' });
    login.submit();
    login.submit();
    harness.detectChanges();
    expect(login.loading()).toBe(true);
    expect(
      harness.routeNativeElement?.querySelector<HTMLButtonElement>('button[type="submit"]')
        ?.disabled,
    ).toBe(true);
    expect(harness.routeNativeElement?.querySelector('[role="status"]')?.textContent).toContain(
      'Verificando',
    );
    flushLogin();
    await harness.fixture.whenStable();
    http.expectOne('/api/casos/1').flush({}, { status: 404, statusText: 'Not found' });
    expect(TestBed.inject(Router).url).toBe('/casos/1');
    expect(login.form.controls.contrasena.value).toBe('');
    expect(TestBed.inject(Session).user()?.nombre).toBe(admin.nombre);
  });

  for (const status of [401, 403, 500, 0]) {
    it(`presenta error ${status} sin revelar credenciales y permite intentar de nuevo`, async () => {
      const harness = await RouterTestingHarness.create();
      const login = await harness.navigateByUrl('/login', Login);
      login.form.patchValue({ correo: admin.correo, contrasena: 'no-publicar' });
      login.submit();
      http.expectOne('/api/auth/csrf').flush(null);
      const request = http.expectOne('/api/auth/login');
      if (status === 0) request.error(new ProgressEvent('error'));
      else request.flush({ error: 'detalle-interno-no-mostrar' }, { status, statusText: 'Error' });
      harness.detectChanges();
      expect(login.loading()).toBe(false);
      expect(login.form.controls.contrasena.value).toBe('');
      expect(TestBed.inject(Session).user()).toBeNull();
      expect(harness.routeNativeElement?.querySelector('[role="alert"]')).toBeTruthy();
      expect(login.error()).not.toContain('detalle-interno');
      expect(login.error()).not.toContain('no-publicar');
      if (status === 401) expect(login.error()).toBe('Correo o contraseña incorrectos.');
    });
  }

  it('muestra mensajes específicos tras abandonar campos y conserva el correo al validar', async () => {
    const harness = await RouterTestingHarness.create();
    const login = await harness.navigateByUrl('/login', Login);
    const root = harness.routeNativeElement!;
    expect(root.querySelector('.field small')).toBeNull();
    const email = root.querySelector<HTMLInputElement>('input[type="email"]')!;
    email.dispatchEvent(new Event('blur'));
    harness.detectChanges();
    expect(root.textContent).toContain('Ingresa tu correo electrónico');
    email.value = 'correo-invalido';
    email.dispatchEvent(new Event('input'));
    login.submit();
    harness.detectChanges();
    expect(root.textContent).toContain('Ingresa un correo electrónico válido');
    expect(root.textContent).toContain('Ingresa tu contraseña');
    expect(email.getAttribute('aria-invalid')).toBe('true');
    expect(document.getElementById(email.getAttribute('aria-describedby')!)).toBeTruthy();
    expect(login.form.controls.correo.value).toBe('correo-invalido');
    http.expectNone('/api/auth/login');
  });

  for (const mantenerSesion of [false, true]) {
    it(`conserva el valor predeterminado y envía mantenerSesion=${mantenerSesion}`, async () => {
      const harness = await RouterTestingHarness.create();
      const login = await harness.navigateByUrl('/login', Login);
      expect(login.form.controls.mantenerSesion.value).toBe(false);
      const root = harness.routeNativeElement!;
      const checkbox = root.querySelector<HTMLInputElement>('input[type="checkbox"]')!;
      if (mantenerSesion) root.querySelector<HTMLLabelElement>('.remember')!.click();
      expect(checkbox.checked).toBe(mantenerSesion);
      login.form.patchValue({ correo: admin.correo, contrasena: 'fixture' });
      login.submit();
      http.expectOne('/api/auth/csrf').flush(null);
      const request = http.expectOne('/api/auth/login');
      expect(request.request.body.mantenerSesion).toBe(mantenerSesion);
      request.flush({}, { status: 401, statusText: 'Unauthorized' });
    });
  }

  for (const destination of [
    'https://evil.example',
    '//evil.example',
    '/usuarios',
    '/grupos/nuevo',
  ]) {
    it(`descarta retorno externo o no autorizado ${destination}`, async () => {
      const harness = await RouterTestingHarness.create();
      const login = await harness.navigateByUrl(
        `/login?returnUrl=${encodeURIComponent(destination)}`,
        Login,
      );
      login.form.patchValue({ correo: admin.correo, contrasena: 'fixture' });
      login.submit();
      flushLogin({ ...admin, rol: 'Asistente', sucursalId: 1 });
      await harness.fixture.whenStable();
      expect(TestBed.inject(Router).url).toBe('/dashboard');
    });
  }

  it('con sesión válida evita login y distingue Panel de control de Resumen', async () => {
    authenticate();
    const harness = await RouterTestingHarness.create();
    await harness.navigateByUrl('/login');
    expect(TestBed.inject(Router).url).toBe('/dashboard');
    await harness.navigateByUrl('/panel-control');
    for (const resource of ['casos', 'demandados', 'actuaciones', 'documentos', 'sucursales']) {
      http.expectOne(`/api/${resource}`).flush([]);
    }
    expect(harness.routeNativeElement?.querySelector('h1')?.textContent).toBe('Panel de control');
    await harness.navigateByUrl('/dashboard');
    expect(harness.routeNativeElement?.querySelector('h1')?.textContent).toContain('Resumen');
  });

  it('bloquea administración y edición por rol también al acceder directamente', async () => {
    authenticate({ ...admin, rol: 'Auditoria' });
    const harness = await RouterTestingHarness.create();
    for (const path of [
      '/usuarios',
      '/auditoria',
      '/casos/nuevo',
      '/casos/1/editar',
      '/roles/1/editar',
    ]) {
      await harness.navigateByUrl(path);
      expect(TestBed.inject(Router).url).toBe('/acceso-denegado');
    }
    expect(TestBed.inject(Session).valid()).toBe(true);
  });

  it('adapta menú y cabecera a identidad real sin selector ficticio', () => {
    authenticate({ ...admin, rol: 'Asistente', sucursalId: 1 });
    const sidebar = TestBed.createComponent(Sidebar);
    sidebar.detectChanges();
    const menu = sidebar.nativeElement as HTMLElement;
    expect(menu.querySelector('a[href="/usuarios"]')).toBeNull();
    expect(menu.querySelector('a[href="/auditoria"]')).toBeNull();
    expect(menu.querySelector('a[href="/grupos"]')).toBeTruthy();
    expect(menu.querySelector('a[href="/roles"]')).toBeTruthy();
    const navbar = TestBed.createComponent(Navbar);
    navbar.detectChanges();
    const header = navbar.nativeElement as HTMLElement;
    expect(header.textContent).toContain(admin.nombre);
    expect(header.textContent).toContain('Sucursal autorizada');
    expect(header.querySelector('select')).toBeNull();
    header.querySelector<HTMLButtonElement>('button')!.click();
    http.expectOne('/api/auth/csrf').flush(null);
    http.expectOne('/api/auth/logout').flush(null);
    expect(TestBed.inject(Session).user()).toBeNull();
  });

  it('muestra administración a Admin y oculta el marco privado en login', async () => {
    const app = TestBed.createComponent(App);
    await TestBed.inject(Router).navigateByUrl('/login');
    await app.whenStable();
    expect((app.nativeElement as HTMLElement).querySelector('app-navbar')).toBeNull();
    authenticate();
    await TestBed.inject(Router).navigateByUrl('/dashboard');
    await app.whenStable();
    const root = app.nativeElement as HTMLElement;
    expect(root.querySelector('a[href="/usuarios"]')).toBeTruthy();
    expect(root.querySelector('a[href="/auditoria"]')).toBeTruthy();
    expect(root.querySelector('app-navbar')).toBeTruthy();
  });
});
import { of } from 'rxjs';
import { CasosConsultaApi } from '../../core/services/casos-consulta-api';
