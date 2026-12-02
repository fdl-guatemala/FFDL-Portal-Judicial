import {
  Component,
  DestroyRef,
  ElementRef,
  Injector,
  computed,
  inject,
  signal,
  viewChild,
} from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { RouterLink } from '@angular/router';
import { Subscription, defaultIfEmpty, finalize, takeUntil } from 'rxjs';
import { PageHeader } from '../../components/page-header/page-header';
import { ConfirmDialog } from '../../components/confirm-dialog/confirm-dialog';
import { Pagination } from '../../components/pagination/pagination';
import { ApiError } from '../../core/http/api-error';
import {
  LegacyFilters,
  LegacyOperation,
  LegacyPresence,
  LegacyPreviewPage,
  LegacyPreviewSummary,
  LegacyReview,
  blockLabels,
  legacyColumns,
  carteraColumns,
  reviewLabels,
  validationLabels,
} from '../../core/models/legacy-preview';
import { LegacyPreviewApi } from '../../core/services/legacy-preview-api';
import { esUuid, rutaLotes } from '../../core/models/legacy-preparacion';
import {
  LegacyPreparacionApi,
  mensajePreparacion,
} from '../../core/services/legacy-preparacion-api';
import { LEGACY_PREPARATION_ENABLED } from '../../core/services/legacy-preview-pilot';
import { SucursalApi, SucursalDto } from '../../core/services/sucursal-api';
import { Session } from '../../core/services/session';

const maximumBytes = 10 * 1024 * 1024;
type ReviewCount = number | 'Cargando…' | 'No disponible';

const presenceLabels: Record<LegacyPresence, string> = {
  PRESENT: 'Presente',
  EXPLICIT_ZERO: 'Cero informado',
  EMPTY_CELL: 'Celda vacía',
  COLUMN_ABSENT: 'Columna ausente',
  ABSENT_MARKER: 'Marcador de ausencia',
  INVALID: 'Valor inválido',
};

@Component({
  selector: 'app-legacy-financiero',
  imports: [PageHeader, Pagination, RouterLink, ConfirmDialog],
  host: { '(window:beforeunload)': 'beforeUnload($event)' },
  templateUrl: './legacy-financiero.html',
  styleUrl: './legacy-financiero.scss',
})
export class LegacyFinanciero {
  readonly session = inject(Session);
  readonly isAdmin = computed(() => this.session.user()?.rol === 'Admin');
  readonly fuente = signal<'EXCEL' | 'CARTERA'>(
    this.session.user()?.rol === 'Admin' ? 'EXCEL' : 'CARTERA',
  );
  readonly sucursal = signal<number | null>(null);
  readonly sucursales = signal<SucursalDto[]>([]);
  readonly branchStatus = signal<'idle' | 'loading' | 'ready' | 'error'>('idle');
  readonly sucursalDestino = computed(() =>
    this.isAdmin() ? this.sucursal() : (this.session.user()?.sucursalId ?? null),
  );
  readonly cartera = computed(() => this.fuente() === 'CARTERA');
  readonly versionPublicacion = signal<number | null>(null);
  readonly publicada = signal<number | null>(null);
  private solicitudPublicacion: string | null = null;
  private readonly publicationDialog = viewChild<ConfirmDialog>('publicationDialog');
  private readonly api = inject(LegacyPreviewApi);
  private readonly injector = inject(Injector);
  private readonly preparationEnabled = inject(LEGACY_PREPARATION_ENABLED);
  private readonly destroyRef = inject(DestroyRef);
  private readonly fileInput = viewChild<ElementRef<HTMLInputElement>>('fileInput');
  private readonly dialog = viewChild<ElementRef<HTMLDialogElement>>('detail');
  private readonly saveDialog = viewChild(ConfirmDialog);
  private readonly saveStatus = viewChild<ElementRef<HTMLElement>>('saveStatus');
  private upload = new Subscription();
  private lotRequests = new Subscription();
  private pageRequest = new Subscription();
  private saveRequest = new Subscription();
  private confirmingId: string | null = null;
  private expiry?: ReturnType<typeof setTimeout>;
  private detailTrigger?: HTMLButtonElement;

  readonly file = signal<File | null>(null);
  readonly summary = signal<LegacyPreviewSummary | null>(null);
  readonly result = signal<LegacyPreviewPage | null>(null);
  readonly selected = signal<LegacyOperation | null>(null);
  readonly error = signal('');
  readonly pageError = signal('');
  readonly analyzing = signal(false);
  readonly loadingPage = signal(false);
  readonly pendingCount = signal<ReviewCount>('Cargando…');
  readonly blockedCount = signal<ReviewCount>('Cargando…');
  readonly filters = signal<LegacyFilters>({});
  readonly total = signal(0);
  readonly page = signal(1);
  readonly size = signal(50);
  readonly rutaLotes = rutaLotes;
  readonly saving = signal(false);
  readonly saveError = signal('');
  readonly receipt = signal<{ id: string; creado: boolean; analisisId?: number } | null>(null);
  readonly preparationAllowed = computed(
    () => this.preparationEnabled && this.session.canVisit('/legacy-financiero'),
  );
  readonly canSave = computed(() => {
    const lot = this.summary();
    return (
      this.preparationAllowed() &&
      lot?.fileValid === true &&
      esUuid(lot.id) &&
      Date.parse(lot.expiresAt) > Date.now()
    );
  });
  readonly sizes = [25, 50, 100];
  readonly columns = computed(() => (this.cartera() ? carteraColumns : legacyColumns));
  readonly validationLabels = validationLabels;
  readonly reviewLabels = reviewLabels;
  readonly blockLabels = blockLabels;
  readonly presenceLabels = presenceLabels;
  readonly reconciliationLabels = {
    WITHIN_TOLERANCE: 'Dentro de la tolerancia de Q0.01',
    OUTSIDE_TOLERANCE: 'Fuera de la tolerancia de Q0.01',
    NOT_EVALUABLE: 'No evaluable',
  };
  readonly validations = Object.entries(validationLabels);
  readonly reviews = Object.entries(reviewLabels);
  readonly blocks = Object.entries(blockLabels);
  readonly validationCounts = computed(() => {
    const summary = this.summary();
    return summary
      ? ([
          ['Total de registros', summary.totalRows],
          ['Elegibles', summary.eligible],
          ['Excluidos', summary.excluded],
          ['Inválidos', summary.invalid],
        ] as const)
      : [];
  });

  constructor() {
    this.session.contextChanges.pipe(takeUntilDestroyed()).subscribe(() => {
      this.clearSensitive();
      this.sucursales.set([]);
      this.branchStatus.set('idle');
      this.sucursal.set(null);
      this.error.set(
        'El contexto de sesión cambió. Seleccione el archivo de nuevo si conserva el acceso.',
      );
    });
    this.destroyRef.onDestroy(() => this.clearSensitive());
  }

  selectFile(input: HTMLInputElement) {
    if (this.saving()) return;
    this.clearLot();
    this.error.set('');
    const file = input.files?.item(0) ?? null;
    if (file && !/\.xlsx$/i.test(file.name))
      this.error.set('Seleccione un archivo con extensión .xlsx.');
    else if (file && file.size === 0) this.error.set('El archivo está vacío.');
    else if (file && file.size > maximumBytes)
      this.error.set('El archivo supera el límite de 10 MiB.');
    this.file.set(this.error() ? null : file);
    if (this.error()) input.value = '';
  }

  analyze() {
    const file = this.file();
    if (this.cartera() && !this.sucursalDestino()) {
      this.error.set('Seleccione la sucursal de destino.');
      return;
    }
    if (!file || this.analyzing() || this.saving() || !this.session.canVisit('/legacy-financiero'))
      return;
    this.clearLot();
    this.error.set('');
    this.analyzing.set(true);
    const analysis = this.cartera()
      ? this.api.analyze(file, {
          fuente: 'CARTERA',
          sucursalId: this.sucursalDestino() ?? undefined,
        })
      : this.api.analyze(file);
    this.upload = analysis.pipe(finalize(() => this.analyzing.set(false))).subscribe({
      next: (summary) => {
        this.summary.set(summary);
        const remaining = Date.parse(summary.expiresAt) - Date.now();
        if (remaining <= 0) {
          this.expire();
          return;
        }
        this.expiry = setTimeout(() => this.expire(), remaining);
        if (summary.fileValid) {
          this.loadPage();
          this.loadCount(summary.id, 'PENDING_REVIEW', this.pendingCount);
          this.loadCount(summary.id, 'BLOCKED', this.blockedCount);
        }
      },
      error: (error: unknown) => this.showError(error, false),
    });
  }

  private loadCount(id: string, review: LegacyReview, count: { set(value: ReviewCount): void }) {
    this.lotRequests.add(
      this.api
        .operations(id, 0, 1, { review })
        .pipe(defaultIfEmpty(null))
        .subscribe({
          next: (response) => count.set(response?.total ?? 'No disponible'),
          error: (error: unknown) => {
            count.set('No disponible');
            if (error instanceof ApiError && [401, 403, 404, 409].includes(error.status))
              this.showError(error, false);
          },
        }),
    );
  }

  setFilter<K extends keyof LegacyFilters>(key: K, value: string) {
    this.filters.update((filters) => ({ ...filters, [key]: value || undefined }));
    this.page.set(1);
    this.loadPage();
  }

  setPage(page: number) {
    if (page === this.page()) return;
    this.page.set(page);
    this.loadPage();
  }

  setSize(size: number) {
    this.size.set(size);
    this.page.set(1);
    this.loadPage();
  }

  loadPage() {
    const summary = this.summary();
    if (!summary?.fileValid) return;
    this.pageRequest.unsubscribe();
    this.closeDetail(false);
    this.result.set(null);
    this.pageError.set('');
    this.loadingPage.set(true);
    this.pageRequest = this.api
      .operations(summary.id, this.page() - 1, this.size(), this.filters())
      .pipe(finalize(() => this.loadingPage.set(false)))
      .subscribe({
        next: (result) => {
          this.total.set(result.total);
          this.result.set(result);
        },
        error: (error: unknown) => this.showError(error, true),
      });
  }

  openDetail(operation: LegacyOperation, trigger: HTMLButtonElement) {
    this.detailTrigger = trigger;
    this.selected.set(operation);
    this.dialog()?.nativeElement.showModal();
  }

  closeDetail(restoreFocus = true) {
    const trigger = this.detailTrigger;
    this.detailTrigger = undefined;
    const dialog = this.dialog()?.nativeElement;
    if (dialog?.open) dialog.close();
    this.selected.set(null);
    if (restoreFocus && trigger?.isConnected) trigger.focus();
  }

  offerSave() {
    const lot = this.summary();
    if (!lot || !this.canSave() || this.saving() || this.receipt()) return;
    this.confirmingId = lot.id;
    this.saveDialog()?.open();
  }

  cancelSave() {
    this.confirmingId = null;
  }

  confirmSave() {
    const id = this.confirmingId;
    this.confirmingId = null;
    const lot = this.summary();
    if (
      !id ||
      id !== lot?.id ||
      Date.parse(lot.expiresAt) <= Date.now() ||
      !this.canSave() ||
      this.saving()
    )
      return;
    this.saveError.set('');
    this.saving.set(true);
    this.saveStatus()?.nativeElement.focus();
    this.saveRequest = this.injector
      .get(LegacyPreparacionApi)
      .guardar(id)
      .pipe(finalize(() => this.saving.set(false)))
      .subscribe({
        next: (receipt) => {
          if (this.preparationAllowed()) this.receipt.set(receipt);
        },
        error: (error: unknown) => {
          if (this.preparationAllowed()) this.saveError.set(mensajePreparacion(error, 'guardar'));
        },
      });
  }

  changeSource(value: string) {
    if (this.saving()) return;
    this.clearSensitive();
    this.fuente.set(value === 'CARTERA' ? 'CARTERA' : 'EXCEL');
    if (this.isAdmin() && this.cartera()) {
      this.branchStatus.set('loading');
      this.sucursales.set([]);
      this.injector
        .get(SucursalApi)
        .list()
        .pipe(takeUntilDestroyed(this.destroyRef), takeUntil(this.session.contextChanges))
        .subscribe({
          next: (rows) => {
            this.sucursales.set(rows);
            this.branchStatus.set('ready');
          },
          error: () => {
            this.branchStatus.set('error');
            this.error.set('No se pudieron cargar las sucursales.');
          },
        });
    }
  }

  changeBranch(value: string) {
    if (this.saving()) return;
    this.clearSensitive();
    this.sucursal.set(value ? Number(value) : null);
  }

  consultarPublicacion() {
    const sucursal = this.summary()?.sucursalId;
    if (!sucursal || this.saving()) return;
    this.saveError.set('');
    this.saving.set(true);
    this.saveRequest = this.injector
      .get(LegacyPreparacionApi)
      .publicacion(sucursal)
      .pipe(finalize(() => this.saving.set(false)))
      .subscribe({
        next: (p) => {
          this.versionPublicacion.set(p.version);
          this.solicitudPublicacion = crypto.randomUUID();
        },
        error: (e: unknown) => this.saveError.set(mensajePreparacion(e, 'guardar')),
      });
  }

  offerPublication() {
    if (this.receipt()?.analisisId && this.versionPublicacion() !== null && !this.saving())
      this.publicationDialog()?.open();
  }

  confirmPublication() {
    const recibo = this.receipt();
    const sucursal = this.summary()?.sucursalId;
    const version = this.versionPublicacion();
    const solicitud = this.solicitudPublicacion;
    if (!recibo?.analisisId || !sucursal || version === null || !solicitud || this.saving()) return;
    this.saving.set(true);
    this.saveError.set('');
    this.saveRequest = this.injector
      .get(LegacyPreparacionApi)
      .publicar({
        sucursalId: sucursal,
        solicitudId: solicitud,
        loteId: recibo.id,
        analisisId: recibo.analisisId,
        versionEsperada: version,
      })
      .pipe(finalize(() => this.saving.set(false)))
      .subscribe({
        next: (p) => this.publicada.set(p.version),
        error: (e: unknown) => this.saveError.set(mensajePreparacion(e, 'guardar')),
      });
  }

  canLeave() {
    return !this.saving();
  }

  beforeUnload(event: BeforeUnloadEvent) {
    if (!this.canLeave()) {
      event.preventDefault();
      event.returnValue = true;
    }
  }

  private showError(error: unknown, pageError: boolean) {
    const status = error instanceof ApiError ? error.status : -1;
    const messages: Record<number, string> = {
      0: 'No se pudo conectar. Puede intentar de nuevo.',
      400: 'La solicitud no es válida. Revise el archivo o los filtros.',
      401: 'La sesión venció. Inicie sesión nuevamente.',
      403: 'La vista previa no está disponible o el acceso fue denegado.',
      404: 'La vista previa ya no está disponible. Analice el archivo de nuevo.',
      409: 'El contexto de sesión cambió. Vuelva a seleccionar el archivo.',
      413: 'El archivo supera el límite de 10 MiB.',
      503: 'El análisis no está disponible temporalmente. Intente más tarde.',
    };
    const message = messages[status] ?? 'No se pudo completar la consulta.';
    if ([401, 403, 409].includes(status)) this.clearSensitive();
    else if (status === 404) this.clearLot();
    else if (pageError) {
      this.pageError.set(message);
      return;
    }
    this.error.set(message);
  }

  private expire() {
    this.clearLot(false);
    this.error.set('La vista previa venció. Analice el archivo de nuevo.');
  }

  private clearLot(resetSave = true) {
    this.cancelSave();
    this.versionPublicacion.set(null);
    this.publicada.set(null);
    this.solicitudPublicacion = null;
    const publication = this.publicationDialog()?.dialog().nativeElement;
    if (publication?.open) publication.close();
    const dialog = this.saveDialog()?.dialog().nativeElement;
    if (dialog?.open) dialog.close();
    if (resetSave) {
      this.saveRequest.unsubscribe();
      this.saveError.set('');
      this.receipt.set(null);
    }
    this.upload.unsubscribe();
    this.lotRequests.unsubscribe();
    this.lotRequests = new Subscription();
    this.pageRequest.unsubscribe();
    clearTimeout(this.expiry);
    this.closeDetail(false);
    this.summary.set(null);
    this.result.set(null);
    this.total.set(0);
    this.pendingCount.set('Cargando…');
    this.blockedCount.set('Cargando…');
    this.filters.set({});
    this.page.set(1);
    this.pageError.set('');
  }

  private clearSensitive() {
    this.clearLot();
    this.file.set(null);
    const input = this.fileInput()?.nativeElement;
    if (input) input.value = '';
  }
}
