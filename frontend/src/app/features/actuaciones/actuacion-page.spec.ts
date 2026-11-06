import { provideHttpClient, withInterceptors } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { Router, provideRouter } from '@angular/router';
import { RouterTestingHarness } from '@angular/router/testing';
import { vi } from 'vitest';
import { routes } from '../../app.routes';
import { Session } from '../../core/services/session';
import { TestSession } from '../../core/services/session.testing';
import { MockStore } from '../../core/services/mock-store';
import { apiErrorInterceptor } from '../../core/http/api-error';
import { sessionInterceptor } from '../../core/http/session-interceptor';
import { registrationFixture } from '../casos/registro/registro.testing';
import { ActuacionPage } from './actuacion-page';
import { ActuacionEditor } from './actuacion-editor';

const caso = registrationFixture.caso,
  person = registrationFixture.demandados[0];
const original = {
  id: 30,
  casoId: 80,
  demandadoId: null as number | null,
  fecha: '2026-11-01',
  descripcion: 'Original',
  usuarioId: 8,
  version: 4,
};
const roles = [
  'Admin',
  'Asistente',
  'Asesor legal',
  'Gerente de sucursal',
  'Gerencia general',
  'Auditoria',
  'Jefe de operaciones',
];
const global = (rol: string) =>
  ['Admin', 'Gerencia general', 'Auditoria', 'Jefe de operaciones'].includes(rol);
function dialog(e: ActuacionEditor) {
  vi.spyOn(e.confirm(), 'open').mockImplementation(() => undefined);
  Object.defineProperty(e.confirm().dialog().nativeElement, 'close', {
    value: vi.fn(),
    configurable: true,
  });
}
function fill(e: ActuacionEditor) {
  e.form.patchValue({ fecha: '2026-11-05', descripcion: 'Gestión registrada' });
}
async function submit(e: ActuacionEditor) {
  const pending = e.requestSave();
  e.answer(true);
  await pending;
}

describe('Entrega 1: páginas reales de creación y edición de actuaciones', () => {
  let http: HttpTestingController, h: RouterTestingHarness;
  beforeEach(async () => {
    TestBed.configureTestingModule({
      providers: [
        provideRouter(routes),
        provideHttpClient(withInterceptors([apiErrorInterceptor])),
        provideHttpClientTesting(),
        { provide: Session, useExisting: TestSession },
        {
          provide: MockStore,
          useFactory: () => {
            throw new Error('No usar MockStore');
          },
        },
      ],
    });
    http = TestBed.inject(HttpTestingController);
    h = await RouterTestingHarness.create();
  });
  afterEach(() => {
    http.verify({ ignoreCancelled: true });
    TestBed.resetTestingModule();
  });
  async function create(cases = [caso]) {
    const p = await h.navigateByUrl('/actuaciones/nuevo?q=gestión&page=2', ActuacionPage);
    http.expectOne('/api/casos').flush(cases);
    h.detectChanges();
    return p;
  }
  async function choose(p: ActuacionPage, id = 80) {
    await p.chooseCase({ target: { value: String(id) } } as unknown as Event);
    http.expectOne('/api/casos/' + id).flush({ ...caso, id });
    http.expectOne('/api/demandados?casoId=' + id).flush([{ ...person, casoId: id }]);
    h.detectChanges();
    const e = p.editor()!;
    dialog(e);
    return e;
  }
  async function edit(individual = false) {
    const p = await h.navigateByUrl('/actuaciones/30/editar?q=gestión&page=2', ActuacionPage);
    http
      .expectOne('/api/actuaciones/30')
      .flush({ ...original, demandadoId: individual ? 90 : null });
    http.expectOne('/api/casos/80').flush(caso);
    if (individual) http.expectOne('/api/demandados/90').flush(person);
    h.detectChanges();
    const e = p.editor()!;
    dialog(e);
    http.expectNone('/api/actuaciones/30');
    return { p, e };
  }
  for (const individual of [false, true]) {
    it(
      'confirma, crea y consulta de nuevo con alcance ' + (individual ? 'individual' : 'general'),
      async () => {
        const p = await create(),
          e = await choose(p);
        fill(e);
        e.setIndividual(individual);
        e.form.controls.demandadoId.setValue(individual ? 90 : 999); // General siempre es null.
        const first = e.requestSave();
        await e.requestSave();
        http.expectNone('/api/actuaciones');
        expect(e.confirm().open).toHaveBeenCalledOnce();
        e.answer(true);
        await first;
        await e.requestSave();
        const request = http.expectOne('/api/actuaciones');
        expect(request.request.method).toBe('POST');
        expect(request.request.body).toEqual({
          casoId: 80,
          demandadoId: individual ? 90 : null,
          fecha: '2026-11-05',
          descripcion: 'Gestión registrada',
        });
        const saved = {
          ...original,
          ...request.request.body,
          usuarioId: TestBed.inject(TestSession).profile().id,
          version: 0,
        };
        request.flush(saved);
        http.expectOne('/api/actuaciones/30').flush(saved);
        http.expectOne('/api/casos/80').flush(caso);
        if (individual) http.expectOne('/api/demandados/90').flush(person);
        h.detectChanges();
        expect(h.routeNativeElement?.textContent).toContain('Actuación guardada');
        expect(h.routeNativeElement?.textContent).toContain('Datos actuales consultados');
        expect(h.routeNativeElement?.querySelector('a.back-link')?.getAttribute('href')).toContain(
          'page=2',
        );
        http.expectNone((r) => r.method === 'POST');
      },
    );
    it(
      'edita solo fecha y descripción con asociaciones y versión originales: ' + individual,
      async () => {
        const { e } = await edit(individual);
        fill(e);
        e.form.controls.demandadoId.setValue(999);
        await submit(e);
        const req = http.expectOne('/api/actuaciones/30');
        expect(req.request.method).toBe('PUT');
        expect(req.request.body).toEqual({
          casoId: 80,
          demandadoId: individual ? 90 : null,
          fecha: '2026-11-05',
          descripcion: 'Gestión registrada',
          version: 4,
        });
        expect(req.request.body.usuarioId).toBeUndefined();
        const saved = { ...original, ...req.request.body, version: 5 };
        req.flush(saved);
        http.expectOne('/api/actuaciones/30').flush(saved);
        http.expectOne('/api/casos/80').flush(caso);
        if (individual) http.expectOne('/api/demandados/90').flush(person);
        h.detectChanges();
        expect(h.routeNativeElement?.textContent).toContain('Gestión registrada');
      },
    );
  }
  it('individual exige un demandado del expediente y rechaza ID manipulado', async () => {
    const e = await choose(await create());
    fill(e);
    e.setIndividual(true);
    await e.requestSave();
    expect(e.error()).toContain('demandado');
    e.form.controls.demandadoId.setValue(999);
    await e.requestSave();
    expect(e.error()).toContain('demandado');
    http.expectNone((r) => r.method !== 'GET');
  });
  for (const fecha of ['', '2026-02-30']) {
    it('rechaza fecha inválida y descripción vacía: ' + fecha, async () => {
      const e = await choose(await create());
      e.form.patchValue({ fecha, descripcion: '   ' });
      await e.requestSave();
      expect(e.form.invalid).toBe(true);
      expect(e.confirm().open).not.toHaveBeenCalled();
      http.expectNone((r) => r.method !== 'GET');
    });
  }
  it('muestra ausencia de expedientes sin inventar opciones', async () => {
    await create([]);
    expect(h.routeNativeElement?.textContent).toContain('No hay expedientes');
    expect(h.routeNativeElement?.querySelector('app-actuacion-editor')).toBeNull();
  });
  it('filtra sucursales y verifica de nuevo el caso antes de cargar demandados', async () => {
    TestBed.inject(TestSession).profile.set({
      id: 2,
      nombre: 'Asistente',
      rol: 'Asistente',
      sucursalId: 1,
    });
    const p = await create([caso, { ...caso, id: 81, sucursalId: 2 }]);
    expect(h.routeNativeElement?.querySelector('option[value="81"]')).toBeNull();
    await p.chooseCase({ target: { value: '80' } } as unknown as Event);
    http.expectOne('/api/casos/80').flush({ ...caso, sucursalId: 2 });
    h.detectChanges();
    expect(h.routeNativeElement?.textContent).toContain('alcance autorizado');
    http.expectNone('/api/demandados?casoId=80');
    expect(p.editor()).toBeUndefined();
  });
  it('no abre el editor con demandados de otro expediente', async () => {
    const p = await create();
    await p.chooseCase({ target: { value: '80' } } as unknown as Event);
    http.expectOne('/api/casos/80').flush(caso);
    http.expectOne('/api/demandados?casoId=80').flush([{ ...person, casoId: 81 }]);
    h.detectChanges();
    expect(p.editor()).toBeUndefined();
    expect(h.routeNativeElement?.textContent).toContain('pertenezcan');
  });
  it('verifica pertenencia al cargar una edición individual', async () => {
    const p = await h.navigateByUrl('/actuaciones/30/editar', ActuacionPage);
    http.expectOne('/api/actuaciones/30').flush({ ...original, demandadoId: 90 });
    http.expectOne('/api/casos/80').flush(caso);
    http.expectOne('/api/demandados/90').flush({ ...person, casoId: 81 });
    h.detectChanges();
    expect(p.editor()).toBeUndefined();
    expect(h.routeNativeElement?.textContent).toContain('relaciones');
  });
  it('409 conserva borrador y solo usa la versión consultada tras confirmar descarte', async () => {
    const { e } = await edit();
    fill(e);
    await submit(e);
    http.expectOne('/api/actuaciones/30').flush({}, { status: 409, statusText: 'Conflict' });
    expect(e.conflict()).toBe(true);
    expect(e.form.controls.descripcion.value).toBe('Gestión registrada');
    await e.requestSave();
    http.expectNone('/api/actuaciones/30');
    e.consultCurrent();
    http
      .expectOne('/api/actuaciones/30')
      .flush({ ...original, version: 5, descripcion: 'De otro usuario' });
    const canceled = e.useCurrent();
    e.answer(false);
    await canceled;
    expect(e.original()?.version).toBe(4);
    const accepted = e.useCurrent();
    e.answer(true);
    await accepted;
    expect(e.original()?.version).toBe(5);
    expect(e.form.controls.descripcion.value).toBe('De otro usuario');
    fill(e);
    await submit(e);
    const req = http.expectOne('/api/actuaciones/30');
    expect(req.request.body.version).toBe(5);
    req.flush({}, { status: 403, statusText: 'Forbidden' });
  });
  it('resultado incierto conserva borrador y revisa historial sin reenviar POST', async () => {
    const p = await create(),
      e = await choose(p);
    fill(e);
    await submit(e);
    http.expectOne('/api/actuaciones').error(new ProgressEvent('error'));
    expect(e.uncertain()).toBe(true);
    await e.requestSave();
    p.reviewHistory();
    http
      .expectOne('/api/actuaciones?casoId=80')
      .flush([{ ...original, descripcion: 'Gestión registrada' }]);
    h.detectChanges();
    expect(p.saved()).toBeNull();
    expect(e.form.controls.descripcion.value).toBe('Gestión registrada');
    http.expectNone((r) => r.method === 'POST');
  });
  it('protege navegación, cancelar y cambio de expediente sin confirmar dos veces', async () => {
    const p = await create([caso, { ...caso, id: 81 }]),
      e = await choose(p);
    fill(e);
    const selection = p.chooseCase({ target: { value: '81' } } as unknown as Event);
    e.answer(false);
    await selection;
    expect(p.selected()?.id).toBe(80);
    http.expectNone('/api/casos/81');
    const navigation = h.navigateByUrl('/actuaciones?q=gestión');
    await vi.waitFor(() => expect(e.confirm().open).toHaveBeenCalledTimes(2));
    e.answer(false);
    await navigation;
    expect(TestBed.inject(Router).url).toContain('/nuevo');
    // The editor emits closed only after the user accepted the discard.
    const cancel = e.cancel();
    e.answer(true);
    await cancel;
    await vi.waitFor(() => expect(TestBed.inject(Router).url).toContain('/actuaciones?q='));
    await vi.waitFor(() =>
      expect(h.routeNativeElement?.querySelector('h1')?.textContent).toBe('Actuaciones judiciales'),
    );
    h.detectChanges();
    http.expectOne('/api/actuaciones').flush([]);
    http.expectOne('/api/casos').flush([]);
    http.expectOne('/api/demandados').flush([]);
    expect(e.confirm().open).toHaveBeenCalledTimes(3);
  });
  it('cambio de sesión cancela lecturas y retira los datos anteriores', async () => {
    const p = await create();
    await p.chooseCase({ target: { value: '80' } } as unknown as Event);
    const pending = http.expectOne('/api/casos/80');
    TestBed.inject(TestSession).logout();
    h.detectChanges();
    expect(p.context()).toBeNull();
    expect(pending.cancelled).toBe(true);
    expect(h.routeNativeElement?.textContent).not.toContain('Persona real');
  });
  for (const status of [403, 404]) {
    it('recupera un error de lectura sin borrar filtros: ' + status, async () => {
      const p = await h.navigateByUrl('/actuaciones/30/editar?q=gestión&page=2', ActuacionPage);
      http.expectOne('/api/actuaciones/30').flush({}, { status, statusText: 'Error' });
      h.detectChanges();
      expect(p.editor()).toBeUndefined();
      expect(p.state().error).not.toBe('');
      expect(TestBed.inject(Router).url).toContain('page=2');
      p.retry.next();
      http.expectOne('/api/actuaciones/30').flush({}, { status: 404, statusText: 'Not found' });
    });
  }
});

describe('Entrega 1: guards con sesión y vista previa reales', () => {
  let http: HttpTestingController;
  beforeEach(() => {
    sessionStorage.clear();
    vi.stubGlobal('BroadcastChannel', undefined);
    TestBed.configureTestingModule({
      providers: [
        provideRouter(routes),
        provideHttpClient(withInterceptors([apiErrorInterceptor, sessionInterceptor])),
        provideHttpClientTesting(),
      ],
    });
    http = TestBed.inject(HttpTestingController);
  });
  afterEach(() => {
    http.verify({ ignoreCancelled: true });
    TestBed.resetTestingModule();
    vi.unstubAllGlobals();
  });
  for (const rol of roles)
    for (const preview of [false, true])
      for (const editing of [false, true]) {
        it(`recarga ${rol}, preview=${preview}, edición=${editing}`, async () => {
          const h = await RouterTestingHarness.create(),
            session = TestBed.inject(Session);
          const url = editing ? '/actuaciones/30/editar?q=regreso' : '/actuaciones/nuevo?q=regreso';
          const nav = h.navigateByUrl(url);
          await vi.waitFor(() => expect(session.recovering()).toBe(true));
          expect(session.user()).toBeNull();
          const usuario = {
            id: 11,
            nombre: 'Prueba',
            correo: 'fixture@example.test',
            rolId: 1,
            rol: preview ? 'Admin' : rol,
            sucursalId: preview || global(rol) ? null : 1,
          };
          http
            .expectOne('/api/auth/me')
            .flush({
              usuario,
              expiresAt: new Date(Date.now() + 3600000).toISOString(),
              persistente: false,
              vistaPrevia: preview
                ? {
                    disponible: true,
                    activa: true,
                    rolId: 2,
                    rol,
                    sucursalId: global(rol) ? null : 1,
                    revision: 'r1',
                  }
                : undefined,
            });
          if (!global(rol))
            http.expectOne('/api/sucursales/1').flush({ id: 1, nombre: 'Autorizada' });
          await nav;
          const allowed = !preview && ['Admin', 'Asistente', 'Asesor legal'].includes(rol);
          expect(TestBed.inject(Router).url).toBe(allowed ? url : '/acceso-denegado');
          if (allowed) {
            if (editing)
              http
                .expectOne('/api/actuaciones/30')
                .flush({}, { status: 404, statusText: 'Not found' });
            else http.expectOne('/api/casos').flush([]);
          } else {
            http.expectNone('/api/actuaciones/30');
            http.expectNone('/api/casos');
          }
        });
      }
});
