import { Component, input } from '@angular/core';
@Component({
  selector: 'app-page-header',
  host: { '[class.figma]': 'figma()', '[class.actions-aside]': 'actionsAside()' },
  styles: `
    :host(.figma) {
      display: block;
      margin-bottom: 35px;
    }
    :host(.figma) .page-header {
      display: block;
      margin: 0;
    }
    :host(.figma) .breadcrumb {
      margin: 0 0 12px;
      color: #617187;
      font-size: 12px;
      line-height: 18px;
    }
    :host(.figma) h1 {
      color: #00234b;
      font-size: 29px;
      font-weight: 700;
      line-height: 43px;
    }
    h1[tabindex='-1']:focus,
    h1[tabindex='-1']:focus-visible {
      outline: none;
      box-shadow: none;
    }
    :host(.figma) .description {
      margin: 3px 0 0;
      color: #617187;
      font-size: 13px;
      line-height: 24px;
    }
    :host(.figma) .actions:empty {
      display: none;
    }
    :host(.actions-aside) .page-header {
      display: flex;
      align-items: flex-start;
      justify-content: space-between;
      gap: 24px;
    }
    :host(.actions-aside) .actions {
      margin: 32px 0 0;
    }
    @media (max-width: 700px) {
      :host(.actions-aside) .page-header {
        flex-direction: column;
        gap: 16px;
      }
      :host(.actions-aside) .actions {
        margin: 0;
      }
      :host(.figma) h1 {
        font-size: 25px;
        line-height: 34px;
      }
    }
  `,
  template: `<header class="page-header">
    <div>
      @if (breadcrumb()) {
        <p class="breadcrumb">{{ breadcrumb() }}</p>
      }
      <h1 tabindex="-1">{{ title() }}</h1>
      @if (description()) {
        <p [class.description]="figma()">{{ description() }}</p>
      }
    </div>
    <div class="actions"><ng-content /></div>
  </header>`,
})
export class PageHeader {
  readonly title = input.required<string>();
  readonly description = input('');
  readonly breadcrumb = input('');
  readonly figma = input(false);
  readonly actionsAside = input(false);
}
