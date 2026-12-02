import { HttpErrorResponse } from '@angular/common/http';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { ActivatedRoute, convertToParamMap, provideRouter } from '@angular/router';
import { BehaviorSubject, EMPTY, Subject } from 'rxjs';
import { ApiError } from '../../core/http/api-error';
import { LotePreparacion, PaginaPreparacion } from '../../core/models/legacy-preparacion';
import { LegacyPreparacionApi } from '../../core/services/legacy-preparacion-api';
import { LegacyPreviewApi } from '../../core/services/legacy-preview-api';
import { LEGACY_PREPARATION_ENABLED } from '../../core/services/legacy-preview-pilot';
import { Session } from '../../core/services/session';
import { LegacyFinanciero } from './legacy-financiero';
import { LegacyLotes } from './legacy-lotes';

const vista = '00000000-0000-0000-0000-000000000011';
const id = '00000000-0000-0000-0000-000000000021';
const otherId = '00000000-0000-0000-0000-000000000022';
const status = (number: number) => new ApiError(new HttpErrorResponse({ status: number }));

describe('Guardar en preparación desde Legacy 2C', () => {
  let fixture: ComponentFixture<LegacyFinanciero>;
  let context: Subject<void>;
  let post: Subject<{ id: string; creado: boolean }>;
  const guardar = vi.fn();

  function setup(enabled?: boolean, allowed = true, fileValid = true, seconds = 30) {
    post = new Subject();
    context = new Subject();
    guardar.mockReset().mockImplementation(() => post);
    TestBed.configureTestingModule({
      imports: [LegacyFinanciero],
      providers: [
        provideRouter([]),
        { provide: LegacyPreviewApi, useValue: {} },
        { provide: LegacyPreparacionApi, useValue: { guardar } },
        {
          provide: Session,
          useValue: {
            user: () => ({ rol: 'Admin', sucursalId: null }),
            branchLabel: () => 'Alcance global',
            canVisit: () => allowed,
            contextChanges: context,
          },
        },
        ...(enabled === undefined
          ? []
          : [{ provide: LEGACY_PREPARATION_ENABLED, useValue: enabled }]),
      ],
    });
    fixture = TestBed.createComponent(LegacyFinanciero);
    fixture.componentInstance.summary.set({
      id: vista,
      expiresAt: new Date(Date.now() + seconds * 1000).toISOString(),
      fileValid,
      totalRows: 1,
      eligible: 1,
      excluded: 0,
      invalid: 0,
      warnings: 0,
      fileIssues: [],
    });
    fixture.detectChanges();
    const dialog = fixture.nativeElement.querySelector(
      'app-confirm-dialog dialog',
    ) as HTMLDialogElement | null;
    if (dialog) {
      dialog.showModal = vi.fn(() => (dialog.open = true));
      dialog.close = vi.fn(() => (dialog.open = false));
    }
    return dialog;
  }

  function saveButton() {
    return (fixture.nativeElement as HTMLElement).querySelector<HTMLButtonElement>(
      '.preparation-actions button',
    )!;
  }

  function confirm(dialog: HTMLDialogElement) {
    const button = dialog.querySelectorAll('button')[1];
    button.click();
    fixture.detectChanges();
  }

  it.each([
    [undefined, true, true, 30],
    [true, false, true, 30],
    [true, true, false, 30],
    [true, true, true, -1],
  ] as const)(
    'oculta el guardado con laboratorio=%s, acceso=%s, estructura=%s, vigencia=%i',
    (enabled, allowed, fileValid, seconds) => {
      setup(enabled, allowed, fileValid, seconds);
      expect(saveButton()).toBeNull();
      expect(guardar).not.toHaveBeenCalled();
    },
  );

  it('abre la confirmación etiquetada y Cancelar nunca inicia un POST', () => {
    const dialog = setup(true)!;
    expect(saveButton().textContent).toContain('Guardar en preparación');
    saveButton().click();
    expect(dialog.open).toBe(true);
    expect(dialog.getAttribute('aria-labelledby')).toBe('legacy-save-confirmation');
    expect(dialog.textContent).toContain('90 días');
    expect(guardar).not.toHaveBeenCalled();
    dialog.querySelector('button')!.click();
    expect(dialog.open).toBe(false);
    fixture.componentInstance.confirmSave();
    expect(guardar).not.toHaveBeenCalled();
  });

  it.each([true, false])('solo un guardado y resultado confirmado creado=%s', (creado) => {
    const dialog = setup(true)!;
    saveButton().click();
    confirm(dialog);
    confirm(dialog);
    expect(guardar.mock.calls).toEqual([[vista]]);
    expect(saveButton().disabled).toBe(true);
    expect(fixture.componentInstance.canLeave()).toBe(false);
    const close = new Event('beforeunload', { cancelable: true });
    window.dispatchEvent(close);
    expect(close.defaultPrevented).toBe(true);
    expect(fixture.nativeElement.textContent).not.toContain('Abrir resumen');
    post.next({ id, creado });
    post.complete();
    fixture.detectChanges();
    expect(fixture.componentInstance.canLeave()).toBe(true);
    expect(fixture.nativeElement.textContent).toContain(creado ? 'Lote guardado' : 'se reutilizó');
    expect(fixture.nativeElement.querySelector(`a[href$="${id}"]`)).toBeTruthy();
  });

  it('permite reintentar con el mismo UUID si se pierde la respuesta', () => {
    const dialog = setup(true)!;
    saveButton().click();
    confirm(dialog);
    post.error(status(0));
    fixture.detectChanges();
    expect(fixture.nativeElement.textContent).toContain('No se recibió la confirmación');
    post = new Subject();
    saveButton().click();
    confirm(dialog);
    expect(guardar.mock.calls).toEqual([[vista], [vista]]);
  });

  it('cancela y limpia recibos, captura y respuestas tardías al cambiar el contexto', () => {
    const dialog = setup(true)!;
    const storage = vi.spyOn(Storage.prototype, 'setItem');
    saveButton().click();
    confirm(dialog);
    context.next();
    expect(post.observed).toBe(false);
    post.next({ id, creado: true });
    fixture.detectChanges();
    expect(fixture.componentInstance.canLeave()).toBe(true);
    expect(fixture.componentInstance.summary()).toBeNull();
    expect(fixture.componentInstance.receipt()).toBeNull();
    expect(storage).not.toHaveBeenCalled();
    storage.mockRestore();
  });
});

describe('Mis lotes financieros', () => {
  let fixture: ComponentFixture<LegacyLotes>;
  let params: BehaviorSubject<ReturnType<typeof convertToParamMap>>;
  let context: Subject<void>;
  let pages: Subject<PaginaPreparacion>[];
  let lots: Subject<LotePreparacion>[];
  const listar = vi.fn();
  const consultar = vi.fn();

  const lote = (overrides: Partial<LotePreparacion> = {}): LotePreparacion => ({
    id,
    fuente: 'EXCEL',
    creadoEn: '2026-11-01T00:00:00Z',
    retenerHasta: '2027-01-30T00:00:00Z',
    estado: 'VIGENTE',
    analisis: {
      numero: 1,
      versionLector: 'lector-lab',
      versionReglas: 'reglas-lab',
      conteos: {
        totalFilas: 5,
        filasVElegibles: 2,
        filasVInvalidas: 1,
        filasFExcluidas: 1,
        filasFInvalidas: 0,
        filasIndicadorInvalido: 1,
      },
    },
    ...overrides,
  });

  function setup(routeId?: string) {
    context = new Subject();
    params = new BehaviorSubject(convertToParamMap(routeId ? { id: routeId } : {}));
    pages = [];
    lots = [];
    listar.mockReset().mockImplementation(() => {
      const page = new Subject<PaginaPreparacion>();
      pages.push(page);
      return page;
    });
    consultar.mockReset().mockImplementation(() => {
      const detail = new Subject<LotePreparacion>();
      lots.push(detail);
      return detail;
    });
    TestBed.configureTestingModule({
      imports: [LegacyLotes],
      providers: [
        provideRouter([]),
        { provide: ActivatedRoute, useValue: { paramMap: params, url: EMPTY } },
        { provide: LegacyPreparacionApi, useValue: { listar, consultar } },
        {
          provide: Session,
          useValue: {
            user: () => ({ rol: 'Admin', sucursalId: null }),
            branchLabel: () => 'Alcance global',
            canVisit: () => true,
            contextChanges: context,
          },
        },
      ],
    });
    fixture = TestBed.createComponent(LegacyLotes);
    fixture.detectChanges();
  }

  it('pide una página, respeta el orden del servidor y ofrece enlaces reales de teclado', () => {
    setup();
    expect(listar.mock.calls).toEqual([[0, 50]]);
    expect(fixture.nativeElement.querySelector('[role=status]').textContent).toContain('Cargando');
    pages[0].next({ lotes: [lote({ id: otherId }), lote()], page: 0, size: 50, total: 52 });
    pages[0].complete();
    fixture.detectChanges();
    const links: HTMLAnchorElement[] = Array.from(
      fixture.nativeElement.querySelectorAll('tbody a'),
    );
    expect(links.map((a) => a.getAttribute('href'))).toEqual([
      '/legacy-financiero/lotes/' + otherId,
      '/legacy-financiero/lotes/' + id,
    ]);
    links[0].focus();
    expect(document.activeElement).toBe(links[0]);
    fixture.nativeElement.querySelector('app-pagination button:last-child').click();
    expect(listar.mock.lastCall).toEqual([1, 50]);
    expect(listar).toHaveBeenCalledTimes(2);
  });

  it('distingue lista vacía de API deshabilitada', () => {
    setup();
    pages[0].error(status(404));
    fixture.detectChanges();
    expect(fixture.nativeElement.textContent).toContain('no está disponible en este entorno');
    expect(fixture.nativeElement.textContent).not.toContain('No hay lotes');
    fixture.componentInstance.load();
    pages[1].next({ lotes: [], page: 0, size: 50, total: 0 });
    fixture.detectChanges();
    expect(fixture.nativeElement.textContent).toContain('No hay lotes');
  });

  it.each([
    ['VIGENTE', 'lector-lab'],
    ['EXPIRADO', 'El lote venció'],
    ['SIN_PLAZO', 'regularización autorizada'],
  ] as const)('la ficha respeta el estado %s', (estado, expected) => {
    setup(id);
    expect(consultar.mock.calls).toEqual([[id]]);
    lots[0].next(lote({ estado, ...(estado === 'SIN_PLAZO' ? { retenerHasta: null } : {}) }));
    fixture.detectChanges();
    expect(fixture.nativeElement.textContent).toContain(expected);
    if (estado !== 'VIGENTE') expect(fixture.nativeElement.textContent).not.toContain('lector-lab');
  });

  it('un lote ajeno o inexistente muestra el mismo mensaje', () => {
    setup(id);
    lots[0].error(status(404));
    fixture.detectChanges();
    expect(fixture.nativeElement.querySelector('[role=alert]').textContent).toBe(
      'El lote no está disponible.',
    );
  });

  it('ignora respuestas de la ficha anterior y limpia la ficha al salir de sesión', () => {
    setup(id);
    params.next(convertToParamMap({ id: otherId }));
    expect(lots[0].observed).toBe(false);
    lots[1].next(lote({ id: otherId }));
    fixture.detectChanges();
    expect(fixture.componentInstance.lote()?.id).toBe(otherId);
    context.next();
    lots[1].next(lote({ id: otherId }));
    fixture.detectChanges();
    expect(fixture.componentInstance.lote()).toBeNull();
    expect(fixture.nativeElement.textContent).not.toContain('lector-lab');
  });
});
