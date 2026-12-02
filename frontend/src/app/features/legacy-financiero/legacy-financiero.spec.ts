import { HttpErrorResponse } from '@angular/common/http';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { Subject } from 'rxjs';
import { ApiError } from '../../core/http/api-error';
import {
  LegacyOperation,
  LegacyPreviewPage,
  LegacyPreviewSummary,
  legacyColumns,
} from '../../core/models/legacy-preview';
import { LegacyPreviewApi } from '../../core/services/legacy-preview-api';
import { Session } from '../../core/services/session';
import { LegacyFinanciero } from './legacy-financiero';

describe('Importación financiera', () => {
  let fixture: ComponentFixture<LegacyFinanciero>;
  let component: LegacyFinanciero;
  let uploads: Subject<LegacyPreviewSummary>;
  let context: Subject<void>;
  let requests: Subject<LegacyPreviewPage>[];
  const analyze = vi.fn();
  const operations = vi.fn();

  beforeEach(() => {
    vi.useFakeTimers();
    uploads = new Subject();
    context = new Subject();
    requests = [];
    analyze.mockReset().mockReturnValue(uploads);
    operations.mockReset().mockImplementation(() => {
      const response = new Subject<LegacyPreviewPage>();
      requests.push(response);
      return response;
    });
    TestBed.configureTestingModule({
      imports: [LegacyFinanciero],
      providers: [
        { provide: LegacyPreviewApi, useValue: { analyze, operations } },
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
    fixture = TestBed.createComponent(LegacyFinanciero);
    component = fixture.componentInstance;
    fixture.detectChanges();
  });

  afterEach(() => {
    fixture.destroy();
    vi.useRealTimers();
  });

  function select(file: File) {
    const input = fixture.nativeElement.querySelector('input') as HTMLInputElement;
    Object.defineProperty(input, 'files', { configurable: true, value: { item: () => file } });
    input.dispatchEvent(new Event('change'));
    fixture.detectChanges();
  }

  function complete(fileValid = true) {
    uploads.next({
      id: 'lote-sintetico',
      expiresAt: new Date(Date.now() + 30_000).toISOString(),
      fileValid,
      totalRows: 3,
      eligible: 1,
      excluded: 1,
      invalid: 1,
      warnings: 0,
      fileIssues: fileValid
        ? []
        : [{ row: 0, column: 'cod_opera', severity: 'ERROR', code: 'COLUMN_MISSING' }],
    });
    uploads.complete();
    fixture.detectChanges();
  }

  function start() {
    select(new File(['fixture'], 'prueba.xlsx'));
    component.analyze();
  }

  it('valida extensión, vacío y tamaño, muestra la carga e impide doble envío', () => {
    select(new File(['fixture'], 'prueba.csv'));
    expect(component.error()).toContain('extensión');
    select(new File([], 'prueba.xlsx'));
    expect(component.error()).toContain('vacío');
    select(new File([new Uint8Array(10 * 1024 * 1024 + 1)], 'prueba.xlsx'));
    expect(component.error()).toContain('10 MiB');
    expect(analyze).not.toHaveBeenCalled();
    start();
    fixture.detectChanges();
    expect(component.file()?.name).toBe('prueba.xlsx');
    const loading = fixture.nativeElement.querySelector('.upload [role="status"]') as HTMLElement;
    expect(loading.textContent).toContain('Analizando archivo');
    expect(loading.closest('[aria-busy="true"]')).toBeNull();
    component.analyze();
    expect(analyze).toHaveBeenCalledTimes(1);
  });

  it('presenta incidencias de un archivo inválido sin consultar filas', () => {
    start();
    complete(false);
    expect(fixture.nativeElement.textContent).toContain('COLUMN_MISSING');
    expect(fixture.nativeElement.querySelector('.review-metrics')).toBeNull();
    expect(operations).not.toHaveBeenCalled();
  });

  it('consulta conteos independientes, ignora páginas anteriores y representa el vacío', () => {
    start();
    complete();
    expect(operations.mock.calls).toEqual([
      ['lote-sintetico', 0, 50, {}],
      ['lote-sintetico', 0, 1, { review: 'PENDING_REVIEW' }],
      ['lote-sintetico', 0, 1, { review: 'BLOCKED' }],
    ]);
    requests[1].error(new ApiError(new HttpErrorResponse({ status: 503 })));
    requests[2].next({ operations: [], page: 0, size: 1, total: 2 });
    component.setPage(2);
    expect(operations.mock.lastCall).toEqual(['lote-sintetico', 1, 50, {}]);
    component.setFilter('validation', 'ELIGIBLE');
    expect(operations.mock.lastCall).toEqual(['lote-sintetico', 0, 50, { validation: 'ELIGIBLE' }]);
    requests[0].next({ operations: [], page: 0, size: 50, total: 98 });
    requests[3].next({ operations: [], page: 1, size: 50, total: 99 });
    expect(component.result()).toBeNull();
    requests[4].next({ operations: [], page: 0, size: 50, total: 0 });
    requests[4].complete();
    fixture.detectChanges();
    expect(fixture.nativeElement.textContent).toContain('No hay operaciones');
    expect(fixture.nativeElement.textContent).toContain('No disponible');
    expect(component.blockedCount()).toBe(2);
  });

  it('anuncia los conteos mientras cargan y se recupera del error con un nuevo análisis', () => {
    start();
    complete();
    const review = () =>
      fixture.nativeElement.querySelectorAll('.review-metrics [aria-live="polite"]');
    const values = () =>
      Array.from(review() as NodeListOf<HTMLElement>, (region) =>
        region.querySelector('dd')?.textContent?.trim(),
      );
    expect(values()).toEqual(['Cargando…', 'Cargando…']);
    expect(review()[0].getAttribute('aria-atomic')).toBe('true');
    requests[1].error(new ApiError(new HttpErrorResponse({ status: 503 })));
    requests[2].next({ operations: [], page: 0, size: 1, total: 0 });
    fixture.detectChanges();
    expect(values()).toEqual(['No disponible', '0']);

    uploads = new Subject();
    analyze.mockReturnValue(uploads);
    component.analyze();
    complete();
    expect(values()).toEqual(['Cargando…', 'Cargando…']);
    requests[2].next({ operations: [], page: 0, size: 1, total: 99 });
    requests[4].next({ operations: [], page: 0, size: 1, total: 1 });
    requests[5].next({ operations: [], page: 0, size: 1, total: 2 });
    fixture.detectChanges();
    expect(values()).toEqual(['1', '2']);
  });

  it('expira el lote y limpia el archivo seleccionado al cambiar de sesión o contexto', () => {
    start();
    complete();
    vi.advanceTimersByTime(30_000);
    expect(component.summary()).toBeNull();
    expect(component.error()).toContain('venció');
    expect(component.file()?.name).toBe('prueba.xlsx');
    context.next();
    expect(component.file()).toBeNull();
    requests[0].next({ operations: [], page: 0, size: 50, total: 99 });
    expect(component.result()).toBeNull();
  });

  it('descarta una carga tardía al cerrar la sesión', () => {
    start();
    context.next();
    complete();
    expect(component.summary()).toBeNull();
    expect(component.file()).toBeNull();
    expect(operations).not.toHaveBeenCalled();
  });

  it('muestra modalidad, cero, ausencia y diferencia exacta, y devuelve el foco al cerrar con Escape', () => {
    start();
    complete();
    const fields = Object.fromEntries(
      legacyColumns.map((column) => [
        column,
        { presence: 'EMPTY_CELL', original: null, value: null },
      ]),
    ) as LegacyOperation['fields'];
    fields.cap_mora = { presence: 'EXPLICIT_ZERO', original: '0.00', value: '0.00' };
    const row: LegacyOperation = {
      previewId: 'lote-sintetico',
      rowNumber: 2,
      fields,
      normalizedCodOpera: '001',
      validation: 'ELIGIBLE',
      review: 'BLOCKED',
      modality: 'UNKNOWN',
      issues: [],
      blockingReasons: ['MODALITY_UNKNOWN'],
      reconciliation: { status: 'WITHIN_TOLERANCE', difference: '0.0100' },
    };
    requests[0].next({ operations: [row], page: 0, size: 50, total: 1 });
    requests[0].complete();
    fixture.detectChanges();
    const dialog = fixture.nativeElement.querySelector('dialog') as HTMLDialogElement;
    // jsdom lacks native modal behavior on some supported versions.
    Object.defineProperties(dialog, {
      showModal: {
        value: () => {
          dialog.open = true;
        },
      },
      close: {
        value: () => {
          dialog.open = false;
        },
      },
    });
    const trigger = fixture.nativeElement.querySelector(
      '[aria-label="Ver detalle de la fila 2"]',
    ) as HTMLButtonElement;
    trigger.click();
    fixture.detectChanges();
    expect(dialog.open).toBe(true);
    expect(dialog.textContent).toContain('Modalidad del crédito pendiente de confirmar.');
    expect(dialog.textContent).toContain('Cero informado');
    expect(dialog.textContent).toContain('Celda vacía');
    expect(dialog.textContent).toContain('Q0.0100');
    dialog.dispatchEvent(new Event('cancel', { cancelable: true }));
    fixture.detectChanges();
    expect(dialog.open).toBe(false);
    expect(document.activeElement).toBe(trigger);
    expect(dialog.textContent).not.toContain('Q0.0100');
  });
});
