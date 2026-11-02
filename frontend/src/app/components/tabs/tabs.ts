import { Component, input } from '@angular/core';
import { RouterLink } from '@angular/router';
export interface Tab {
  key: string;
  label: string;
}
@Component({
  selector: 'app-tabs',
  imports: [RouterLink],
  template: ` <nav class="tabs" aria-label="Secciones del expediente">
    @for (tab of tabs(); track tab.key) {
      <a
        [routerLink]="[]"
        [queryParams]="{ tab: tab.key }"
        queryParamsHandling="merge"
        [class.active]="active() === tab.key"
        [attr.aria-current]="active() === tab.key ? 'page' : null"
        >{{ tab.label }}</a
      >
    }
  </nav>`,
})
export class Tabs {
  readonly tabs = input.required<Tab[]>();
  readonly active = input.required<string>();
}
