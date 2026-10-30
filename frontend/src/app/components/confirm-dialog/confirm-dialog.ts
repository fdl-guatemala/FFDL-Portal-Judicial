import { Component, ElementRef, input, output, viewChild } from '@angular/core';
@Component({
  selector: 'app-confirm-dialog',
  template: `<dialog #dialog aria-labelledby="confirm-title" (cancel)="closed.emit()">
    <h2 id="confirm-title">Confirmar operación simulada</h2>
    <p>{{ message() }}</p>
    <div class="actions">
      <button type="button" (click)="dialog.close(); closed.emit()">Cancelar</button
      ><button type="button" (click)="dialog.close(); confirmed.emit()">Confirmar</button>
    </div>
  </dialog>`,
})
export class ConfirmDialog {
  readonly message = input('Los cambios se guardarán solo en memoria.');
  readonly confirmed = output();
  readonly closed = output();
  readonly dialog = viewChild.required<ElementRef<HTMLDialogElement>>('dialog');
  open() {
    this.dialog().nativeElement.showModal();
  }
}
