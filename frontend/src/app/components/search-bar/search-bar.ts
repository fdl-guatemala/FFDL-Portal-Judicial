import { Component, model } from '@angular/core';
@Component({
  selector: 'app-search-bar',
  template: `<label
    >Buscar
    <input
      type="search"
      [value]="query()"
      (input)="update($event)"
      placeholder="Buscar en el listado"
  /></label>`,
})
export class SearchBar {
  readonly query = model('');
  update(event: Event) {
    this.query.set((event.target as HTMLInputElement).value);
  }
}
