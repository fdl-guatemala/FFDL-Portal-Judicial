import { Component, input } from '@angular/core';
import { RouterLink } from '@angular/router';
@Component({
  selector: 'app-form-actions',
  imports: [RouterLink],
  template: `<div class="actions">
    <button type="submit" [disabled]="disabled()">Guardar simulación</button
    ><a [routerLink]="cancelLink()">Cancelar</a>
  </div>`,
})
export class FormActions {
  readonly cancelLink = input.required<string>();
  readonly disabled = input(false);
}
