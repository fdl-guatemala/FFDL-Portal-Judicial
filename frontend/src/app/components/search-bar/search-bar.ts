import { Component, input, model } from '@angular/core';
@Component({
  selector: 'app-search-bar',
  host: { '[class.institutional]': 'institutional()', '[class.figma]': 'figma()' },
  styles: `
    :host {
      display: block;
      min-width: 0;
    }
    :host(.institutional) label {
      display: flex;
      flex-direction: column;
      gap: 6px;
      color: #526581;
      font-size: 12px;
    }
    :host(.institutional) input {
      width: 100%;
      min-width: 0;
      min-height: 42px;
      border: 1px solid #dbe5f2;
      border-radius: 7px;
      color: #00234b;
      background: #f5f7fb;
    }
    :host(.figma) label {
      display: flex;
      flex-direction: column;
      gap: 6px;
      color: #64748b;
      font-size: 11px;
      line-height: 18px;
    }
    :host(.figma) input {
      width: 100%;
      min-height: 41px;
      padding: 9px 12px;
      border: 1px solid #dfe6ef;
      border-radius: 7px;
      color: #172b47;
      background: #fff;
      font-size: 12px;
    }
    :host(.figma) input::placeholder {
      color: #526581;
      opacity: 1;
    }
  `,
  template: `<label
    >{{ label() }}
    <input type="search" [value]="query()" (input)="update($event)" [placeholder]="placeholder()"
  /></label>`,
})
export class SearchBar {
  readonly institutional = input(false);
  readonly figma = input(false);
  readonly label = input('Buscar');
  readonly placeholder = input('Buscar en el listado');
  readonly query = model('');
  update(event: Event) {
    this.query.set((event.target as HTMLInputElement).value);
  }
}
