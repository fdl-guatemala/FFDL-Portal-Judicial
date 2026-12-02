import { Component, Injector, effect, inject, input, signal, viewChild } from '@angular/core';
import { FormControl, ReactiveFormsModule, Validators } from '@angular/forms';
import { FormField } from '../../../components/form-field/form-field';
import {
  costasProcesalesCalculadas,
  gastosCobranzaAltaManual,
  montoCalculado,
} from './importe-calculado';
import { DefendantForm, defendantFields, invalidarCartera, moneyKeys } from './registro-form';
import { Subscription } from 'rxjs';
import { RegistroApi } from '../../../core/services/registro-api';
import { Session } from '../../../core/services/session';
import { ApiError } from '../../../core/http/api-error';
import { CarteraSugerencia } from '../../../core/models/registro-api';
import {
  LEGACY_PREPARATION_ENABLED,
  LEGACY_PREVIEW_ENABLED,
} from '../../../core/services/legacy-preview-pilot';
import { ConfirmDialog } from '../../../components/confirm-dialog/confirm-dialog';

const camposSugeridos = ['nombre', 'capital', 'gastosAdministrativos', 'mora'] as const;

@Component({
  selector: 'app-demandado-registro',
  imports: [FormField, ReactiveFormsModule, ConfirmDialog],
  styles: `
    .cartera-search {
      margin-bottom: 20px;
    }
    .cartera-actions {
      display: flex;
      flex-wrap: wrap;
      gap: 8px;
      margin-top: 10px;
    }
    .cartera-actions button {
      min-height: 41px;
      border: 1px solid #dfe6ef;
      border-radius: 8px;
      padding: 10px 16px;
      background: #fff;
      color: #00234b;
      font-size: 13px;
    }
    .cartera-actions button:disabled {
      opacity: 0.6;
    }
    .cartera-search p {
      color: #526581;
      font-size: 12px;
      overflow-wrap: anywhere;
    }
    .field input.calculated-amount {
      background: #fff5d7;
      color: #00234b;
      font-weight: 600;
    }
    .calculated-help {
      color: #526581;
      font-size: 12px;
      margin: 6px 0 0;
    }
    .form-grid {
      grid-template-columns: repeat(2, minmax(0, 1fr));
      gap: 12px 32px;
    }
    @media (max-width: 700px) {
      .form-grid {
        grid-template-columns: 1fr;
      }
    }
  `,
  template: `@if (carteraEnabled) {
      <div class="cartera-search" [attr.aria-busy]="searching()">
        <app-form-field
          [field]="{ key: 'codOpera', label: 'Código de asistencia (cod_opera)', max: 150 }"
          [control]="codigo"
          (keydown.enter)="$event.preventDefault(); buscar()"
          [idPrefix]="prefix()"
          autocomplete="off"
        />
        <div class="cartera-actions">
          <button
            type="button"
            (click)="buscar()"
            [disabled]="!canSearch() || searching() || codigo.invalid || !codigo.value.trim()"
          >
            {{ searching() ? 'Consultando…' : 'Buscar asistencia' }}
          </button>
          <button type="button" (click)="continuarManual()">Continuar con registro manual</button>
        </div>
        <p [id]="prefix() + 'cartera-status'" role="status" aria-live="polite">{{ status() }}</p>
        <p>
          Puede corregir el nombre y los importes sugeridos. Cada demandado se consulta
          individualmente; revise los importes antes de guardar.
        </p>
      </div>
      <app-confirm-dialog
        #replaceDialog
        [titleId]="prefix() + 'cartera-confirm-title'"
        title="Reemplazar datos escritos"
        message="Hay un nombre o importes escritos diferentes de la sugerencia. ¿Desea reemplazarlos por los datos de la cartera? Si cancela, se conservan como correcciones manuales y se completan solo los campos vacíos sin editar."
        confirmLabel="Reemplazar datos"
        [styled]="true"
        (confirmed)="aplicar(true)"
        (closed)="aplicar(false)"
      />
    }
    <div class="form-grid">
      @for (field of fields; track field.key) {
        @if (field.key === 'montoDemanda') {
          <div class="field">
            <label [for]="prefix() + 'monto-calculado'">Monto de demanda (automático)</label>
            <input
              [id]="prefix() + 'monto-calculado'"
              type="text"
              class="calculated-amount"
              readonly
              [value]="preview()"
              placeholder="Complete los seis conceptos"
            />
            <p class="calculated-help">El servidor confirma el importe al guardar.</p>
          </div>
        } @else {
          <app-form-field
            [field]="field"
            [control]="control(field.key)"
            [idPrefix]="prefix()"
            [inputMode]="moneyKeys.includes(field.key) ? 'decimal' : null"
          />
        }
      }
      <div class="field">
        <label [for]="prefix() + 'gastos-cobranza'">Gastos de cobranza</label>
        <input
          [id]="prefix() + 'gastos-cobranza'"
          type="text"
          readonly
          [value]="'Q' + gastosCobranza"
        />
      </div>
    </div>`,
})
export class DemandadoForm {
  private readonly injector = inject(Injector);
  readonly carteraEnabled = inject(LEGACY_PREVIEW_ENABLED) && inject(LEGACY_PREPARATION_ENABLED);
  readonly sucursalId = input<number | null>(null);
  readonly form = input.required<DefendantForm>();
  readonly codigo = new FormControl('', {
    nonNullable: true,
    validators: [Validators.maxLength(150)],
  });
  readonly searching = signal(false);
  readonly status = signal('Busque una asistencia o complete el registro manual.');
  readonly replaceDialog = viewChild<ConfirmDialog>('replaceDialog');
  private request?: Subscription;
  private expiry?: ReturnType<typeof setTimeout>;
  private generation = 0;
  private pending: { value: CarteraSugerencia; generation: number; branch: number } | null = null;
  private applying = false;
  canSearch(): boolean {
    if (!this.carteraEnabled) return false;
    const session = this.injector.get(Session);
    const branch = this.sucursalId();
    return (
      session.valid() &&
      session.editor() &&
      !session.contextChanging() &&
      branch !== null &&
      (session.admin() || session.profile().sucursalId === branch)
    );
  }
  private cancel(): void {
    this.generation++;
    this.request?.unsubscribe();
    this.request = undefined;
    clearTimeout(this.expiry);
    this.pending = null;
    this.searching.set(false);
    const dialog = this.replaceDialog()?.dialog().nativeElement;
    if (dialog?.open) dialog.close();
  }
  private invalidate(message: string): void {
    this.cancel();
    invalidarCartera(this.form());
    this.status.set(message);
  }
  continuarManual(): void {
    this.cancel();
    this.form().controls.cartera.setValue(null);
    this.form().controls.carteraPendiente.setValue(false);
    this.codigo.setValue('', { emitEvent: false });
    this.status.set(
      'Registro manual. Se conservan el nombre, la referencia escrita y los importes.',
    );
  }
  buscar(): void {
    if (!this.canSearch() || this.searching() || this.codigo.invalid || !this.codigo.value.trim())
      return;
    this.cancel();
    invalidarCartera(this.form());
    this.form().controls.carteraPendiente.setValue(true);
    const generation = this.generation;
    const branch = this.sucursalId()!;
    const code = this.codigo.value;
    this.searching.set(true);
    this.status.set('Consultando la cartera vigente de la sucursal…');
    this.request = this.injector
      .get(RegistroApi)
      .buscarCartera(branch, code)
      .subscribe({
        next: (value) => {
          if (
            generation !== this.generation ||
            branch !== this.sucursalId() ||
            code !== this.codigo.value ||
            !this.canSearch()
          )
            return;
          this.searching.set(false);
          if (
            !value?.procedenciaCartera ||
            !value.codOpera ||
            !value.nombre ||
            !Number.isFinite(Date.parse(value.expiresAt)) ||
            Date.parse(value.expiresAt) <= Date.now()
          ) {
            this.status.set(
              'La referencia ha vencido. Realice una nueva consulta o continúe manualmente.',
            );
            return;
          }
          this.pending = { value, generation, branch };
          const suggestions = this.sugerencias(value);
          if (
            camposSugeridos.some((key) => {
              const control = this.form().controls[key];
              return (
                suggestions[key] !== undefined &&
                control.value !== suggestions[key] &&
                (control.dirty || !!control.value.trim())
              );
            })
          ) {
            this.status.set(
              'Confirme si desea reemplazar los datos escritos o conservarlos como correcciones manuales.',
            );
            this.replaceDialog()?.open();
          } else this.aplicar(true);
        },
        error: (error: unknown) => {
          if (generation !== this.generation) return;
          this.searching.set(false);
          this.status.set(
            error instanceof ApiError && error.status === 404
              ? 'Asistencia no disponible: puede no existir, estar duplicada, ser inelegible o pertenecer a una fuente vencida. Consulte otro código o continúe manualmente.'
              : error instanceof ApiError && error.status === 409
                ? 'La publicación cambió o la referencia venció. Realice una nueva consulta.'
                : 'No se pudo consultar la asistencia. Revise la conexión y sus permisos, vuelva a consultar o continúe manualmente.',
          );
        },
      });
  }
  private sugerencias(value: CarteraSugerencia) {
    // Transporte de las bases ya calculadas por el servidor; no deriva importes del origen.
    return {
      nombre: value.nombre,
      capital: value.importesSugeridos?.capital,
      gastosAdministrativos: value.importesSugeridos?.gastosAdministrativos,
      mora: value.importesSugeridos?.mora,
    };
  }
  aplicar(replaceData: boolean): void {
    const pending = this.pending;
    this.pending = null;
    if (
      !pending ||
      pending.generation !== this.generation ||
      pending.branch !== this.sucursalId() ||
      !this.canSearch()
    )
      return;
    const value = pending.value;
    if (Date.parse(value.expiresAt) <= Date.now()) {
      this.status.set('La referencia ha vencido. Realice una nueva consulta.');
      return;
    }
    this.applying = true;
    const form = this.form();
    const suggestions = this.sugerencias(value);
    const patch: Partial<Record<(typeof camposSugeridos)[number], string>> = {};
    for (const key of camposSugeridos) {
      const control = form.controls[key];
      if (
        suggestions[key] !== undefined &&
        (replaceData || (!control.dirty && !control.value.trim()))
      )
        patch[key] = suggestions[key];
    }
    form.patchValue(patch);
    form.controls.referenciaOrigen.setValue(value.codOpera);
    this.codigo.setValue(value.codOpera, { emitEvent: false });
    form.controls.cartera.setValue({
      token: value.procedenciaCartera,
      codOpera: value.codOpera,
      sucursalId: pending.branch,
      expiresAt: value.expiresAt,
    });
    form.controls.carteraPendiente.setValue(false);
    form.markAsDirty();
    this.applying = false;
    this.status.set(
      'Asistencia consultada. Revise el nombre y los importes; puede corregirlos antes de guardar. Se admiten hasta dos decimales, sin redondeo automático.',
    );
    this.expiry = setTimeout(
      () =>
        this.invalidate('La referencia ha vencido. Consulte nuevamente o continúe manualmente.'),
      Math.min(Date.parse(value.expiresAt) - Date.now(), 2147483647),
    );
  }
  readonly prefix = input.required<string>();
  readonly fields = defendantFields;
  readonly moneyKeys = moneyKeys;
  readonly preview = signal('');
  readonly gastosCobranza = gastosCobranzaAltaManual;
  constructor() {
    effect((onCleanup) => {
      if (!this.carteraEnabled) return;
      const form = this.form();
      this.sucursalId();
      const session = this.injector.get(Session);
      session.profile();
      session.contextChanging();
      session.editor();
      const invalidate = () =>
        this.invalidate(
          'El código, la sucursal o el contexto cambiaron. Consulte nuevamente o continúe manualmente.',
        );
      invalidate();
      const codeSub = this.codigo.valueChanges.subscribe(invalidate);
      const refSub = form.controls.referenciaOrigen.valueChanges.subscribe(() => {
        if (!this.applying && (form.controls.cartera.value || this.pending)) invalidate();
      });
      const contextSub = session.contextChanges.subscribe(invalidate);
      const sourceSub = form.controls.cartera.valueChanges.subscribe((source) => {
        if (!source && !this.applying) {
          this.cancel();
          this.status.set('La referencia se invalidó. Consulte nuevamente o continúe manualmente.');
        }
      });
      onCleanup(() => {
        codeSub.unsubscribe();
        refSub.unsubscribe();
        contextSub.unsubscribe();
        sourceSub.unsubscribe();
        this.cancel();
      });
    });
    effect((onCleanup) => {
      const form = this.form();
      const refresh = () => {
        const costs = form.controls.costasProcesales;
        if (!costs.dirty) {
          const calculated = costasProcesalesCalculadas(form.getRawValue());
          if (costs.value !== calculated) costs.setValue(calculated, { emitEvent: false });
        }
        this.preview.set(
          montoCalculado({ ...form.getRawValue(), gastosCobranza: this.gastosCobranza }),
        );
      };
      refresh();
      const subscription = form.valueChanges.subscribe(refresh);
      onCleanup(() => subscription.unsubscribe());
    });
  }
  control(key: string): FormControl {
    return this.form().controls[key as keyof DefendantForm['controls']];
  }
}
