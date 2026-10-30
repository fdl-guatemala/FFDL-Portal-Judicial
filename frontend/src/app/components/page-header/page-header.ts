import { Component, input } from '@angular/core';
@Component({
  selector: 'app-page-header',
  template: `<header class="page-header">
    <div>
      <h1 tabindex="-1">{{ title() }}</h1>
      @if (description()) {
        <p>{{ description() }}</p>
      }
    </div>
    <div class="actions"><ng-content /></div>
  </header>`,
})
export class PageHeader {
  readonly title = input.required<string>();
  readonly description = input('');
}
