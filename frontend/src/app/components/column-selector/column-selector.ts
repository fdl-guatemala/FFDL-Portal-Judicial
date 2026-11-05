import { Component, input, model, signal } from '@angular/core';
import { Field } from '../../core/models/prototype';
@Component({
  selector: 'app-column-selector',
  host: { '[class.compact]': 'compact()' },
  template: `<details #panel (toggle)="opened(panel.open)">
    <summary #trigger>
      {{ compact() ? 'Columnas' : 'Columnas · ' + selected().length + ' visibles' }}
    </summary>
    <div class="options">
      <fieldset>
        <legend>Columnas visibles</legend>
        @for (f of fields(); track f.key) {
          <label
            ><input type="checkbox" [checked]="keys().includes(f.key)" (change)="toggle(f.key)" />
            {{ f.label }}</label
          >
        }
      </fieldset>
      @if (staged()) {
        <p>
          {{ draft().length }} de {{ fields().length }} seleccionadas. Las columnas adicionales se
          muestran mediante desplazamiento horizontal.
        </p>
        <div class="actions">
          <button type="button" (click)="reset()">Restablecer</button>
          <button type="button" (click)="opened(false); panel.open = false; trigger.focus()">
            Cancelar
          </button>
          <button
            class="apply"
            type="button"
            [disabled]="!draft().length"
            (click)="apply(); panel.open = false; trigger.focus()"
          >
            Aplicar
          </button>
        </div>
      }
    </div>
  </details>`,
  styles: `
    details {
      margin: 16px 0;
      border: 1px solid #dbe5f2;
      border-radius: 12px;
      background: white;
      padding: 16px;
      color: #00234b;
    }
    summary {
      cursor: pointer;
      background: #ffde6a;
      padding: 10px 14px;
      border-radius: 7px;
      width: fit-content;
      font-weight: 600;
    }
    fieldset {
      margin: 16px 0;
      border: 0;
      padding: 0;
      display: grid;
      grid-template-columns: repeat(3, minmax(0, 1fr));
      gap: 10px 20px;
    }
    legend {
      font-weight: 600;
      margin-bottom: 16px;
    }
    label {
      display: flex;
      align-items: center;
      gap: 8px;
      font-size: 12px;
    }
    input {
      accent-color: #00234b;
    }
    p {
      font-size: 12px;
      color: #526581;
    }
    button {
      border: 1px solid #dbe5f2;
      border-radius: 7px;
      padding: 10px 16px;
    }
    .apply {
      background: #00234b;
      color: white;
    }
    :host(.compact) {
      position: relative;
      display: block;
    }
    :host(.compact) details {
      margin: 0;
      padding: 0;
      background: transparent;
      border: 0;
      border-radius: 0;
    }
    :host(.compact) summary {
      list-style: none;
      background: transparent;
      color: #526581;
      font-size: 13px;
      font-weight: 400;
      padding: 6px;
      border-radius: 4px;
    }
    :host(.compact) summary::after {
      content: '⌄';
      margin-left: 7px;
    }
    :host(.compact) .options {
      position: absolute;
      top: calc(100% + 10px);
      right: 0;
      z-index: 20;
      width: min(680px, calc(100vw - 64px));
      max-height: 65vh;
      overflow: auto;
      background: #fff;
      border: 1px solid #dbe5f2;
      padding: 18px;
      border-radius: 10px;
      box-shadow: 0 12px 32px #00234b20;
    }
    @media (max-width: 900px) {
      fieldset {
        grid-template-columns: repeat(2, minmax(0, 1fr));
      }
    }
    @media (max-width: 600px) {
      fieldset {
        grid-template-columns: minmax(0, 1fr);
      }
    }
  `,
})
export class ColumnSelector {
  readonly fields = input.required<Field[]>();
  readonly selected = model.required<string[]>();
  readonly staged = input(false);
  readonly compact = input(false);
  readonly defaults = input<string[]>([]);
  readonly draft = signal<string[]>([]);
  keys() {
    return this.staged() ? this.draft() : this.selected();
  }
  opened(open: boolean) {
    if (open || this.staged()) this.draft.set([...this.selected()]);
  }
  apply() {
    if (this.draft().length) this.selected.set([...this.draft()]);
  }
  reset() {
    this.draft.set([...this.defaults()]);
  }
  toggle(key: string) {
    (this.staged() ? this.draft : this.selected).update((keys) =>
      keys.includes(key) ? keys.filter((k) => k !== key) : [...keys, key],
    );
  }
}
