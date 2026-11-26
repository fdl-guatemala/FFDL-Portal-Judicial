import { Component, computed, input, model } from '@angular/core';
@Component({
  selector: 'app-pagination',
  template: `@if (integrated()) {
      <nav class="table-footer" [attr.aria-label]="'Paginación de ' + recordLabel()">
        <span role="status"
          >Mostrando {{ total() ? (page() - 1) * size() + 1 : 0 }}–{{ end() }} de {{ total() }}
          {{ recordLabel() }}</span
        >
        <div class="footer-controls">
          <label
            >Por página<select [value]="size()" (change)="resize($event)">
              @for (n of sizes(); track n) {
                <option [value]="n" [selected]="n === size()">{{ n }}</option>
              }
            </select></label
          >
          <button type="button" [disabled]="page() <= 1" (click)="page.set(page() - 1)">
            ← Anterior
          </button>
          <button type="button" [disabled]="page() >= pages()" (click)="page.set(page() + 1)">
            Siguiente →
          </button>
        </div>
      </nav>
    } @else {
      <div class="actions" role="navigation" aria-label="Paginación">
        <button type="button" [disabled]="page() <= 1" (click)="page.set(page() - 1)">
          Anterior</button
        ><span role="status">Página {{ page() }} de {{ pages() }} · {{ total() }} registros</span
        ><button type="button" [disabled]="page() >= pages()" (click)="page.set(page() + 1)">
          Siguiente</button
        ><label
          >Por página
          <select [value]="size()" (change)="resize($event)">
            @for (n of sizes(); track n) {
              <option [value]="n" [selected]="n === size()">{{ n }}</option>
            }
          </select></label
        >
      </div>
    }`,
  styles: `
    .table-footer {
      border-right: 0;
      border-bottom: 0;
      display: flex;
      align-items: center;
      justify-content: space-between;
      gap: 16px;
      padding: 12px 18px;
      background: #fff;
      color: #526581;
      font-size: 12px;
      border-top: 1px solid #e3eaf2;
    }
    .footer-controls {
      display: flex;
      gap: 8px;
      align-items: center;
    }
    .footer-controls button,
    .footer-controls select {
      min-height: 36px;
      border: 1px solid #dbe5f2;
      border-radius: 7px;
      background: #fff;
      color: #00234b;
      font-size: 12px;
      padding: 8px 12px;
    }
    .footer-controls button {
      font-weight: 600;
    }
    .footer-controls button:disabled {
      color: #68798e;
      background: #f8fafc;
    }
    .footer-controls label {
      display: flex;
      align-items: center;
      gap: 6px;
      font-size: 12px;
    }
    @media (max-width: 700px) {
      .table-footer {
        align-items: flex-start;
        flex-direction: column;
        padding: 14px;
      }
      .footer-controls {
        flex-wrap: wrap;
      }
    }
  `,
})
export class Pagination {
  readonly total = input.required<number>();
  readonly size = model(10);
  readonly page = model(1);
  readonly sizes = input([10, 25, 50]);
  readonly integrated = input(false);
  readonly recordLabel = input('expedientes');
  readonly end = computed(() => Math.min(this.page() * this.size(), this.total()));
  readonly pages = computed(() => Math.max(1, Math.ceil(this.total() / this.size())));
  resize(e: Event) {
    this.size.set(Number((e.target as HTMLSelectElement).value));
    this.page.set(1);
  }
}
