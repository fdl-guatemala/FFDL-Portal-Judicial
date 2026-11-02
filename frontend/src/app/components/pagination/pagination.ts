import { Component, computed, input, model } from '@angular/core';
@Component({
  selector: 'app-pagination',
  template: `<div class="actions" aria-label="Paginación">
    <button type="button" [disabled]="page() <= 1" (click)="page.set(page() - 1)">Anterior</button
    ><span role="status">Página {{ page() }} de {{ pages() }} · {{ total() }} registros</span
    ><button type="button" [disabled]="page() >= pages()" (click)="page.set(page() + 1)">
      Siguiente</button
    ><label
      >Por página
      <select [value]="size()" (change)="resize($event)">
        @for (n of sizes; track n) {
          <option [value]="n">{{ n }}</option>
        }
      </select></label
    >
  </div>`,
})
export class Pagination {
  readonly total = input.required<number>();
  readonly size = model(10);
  readonly page = model(1);
  readonly sizes = [10, 25, 50];
  readonly pages = computed(() => Math.max(1, Math.ceil(this.total() / this.size())));
  resize(e: Event) {
    this.size.set(Number((e.target as HTMLSelectElement).value));
    this.page.set(1);
  }
}
