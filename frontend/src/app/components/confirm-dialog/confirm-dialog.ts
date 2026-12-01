import { Component, DestroyRef, ElementRef, inject, input, output, viewChild } from '@angular/core';
@Component({
  selector: 'app-confirm-dialog',
  host: { '[class.styled]': 'styled()' },
  styleUrl: './confirm-dialog.scss',
  template: `<dialog #dialog [attr.aria-labelledby]="titleId()" (cancel)="closed.emit()">
    <h2 [id]="titleId()">{{ title() }}</h2>
    <p>{{ message() }}</p>
    <div class="actions">
      <button
        [class.action-button]="styled()"
        type="button"
        (click)="dialog.close(); closed.emit()"
      >
        Cancelar</button
      ><button
        [class.action-button]="styled()"
        [class.primary]="styled() && !warning()"
        [class.warning]="styled() && warning()"
        [class.danger]="styled() && danger()"
        type="button"
        (click)="dialog.close(); confirmed.emit()"
      >
        {{ confirmLabel() }}
      </button>
    </div>
  </dialog>`,
})
export class ConfirmDialog {
  readonly styled = input(false);
  readonly warning = input(false);
  readonly danger = input(false);
  readonly confirmLabel = input('Confirmar');
  readonly title = input('Confirmar operación simulada');
  readonly titleId = input('confirm-title');
  readonly message = input('Los cambios se guardarán solo en memoria.');
  readonly confirmed = output();
  readonly closed = output();
  readonly dialog = viewChild.required<ElementRef<HTMLDialogElement>>('dialog');
  private resolveAnswer: ((accepted: boolean) => void) | null = null;

  constructor() {
    inject(DestroyRef).onDestroy(() => this.resolveAnswer?.(false));
  }

  get awaitingAnswer() {
    return this.resolveAnswer !== null;
  }

  ask(): Promise<boolean> {
    if (this.awaitingAnswer) return Promise.resolve(false);
    return new Promise((resolve) => {
      this.resolveAnswer = resolve;
      this.open();
    });
  }

  answer(accepted: boolean): void {
    const resolve = this.resolveAnswer;
    this.resolveAnswer = null;
    if (resolve) {
      this.dialog().nativeElement.close();
      resolve(accepted);
    }
  }

  open() {
    this.dialog().nativeElement.showModal();
  }
}
