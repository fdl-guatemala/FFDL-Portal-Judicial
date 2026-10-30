import { Component, inject, input } from '@angular/core';
import { Field, Row } from '../../core/models/prototype';
import { MockStore } from '../../core/services/mock-store';
@Component({
  selector: 'app-record-details',
  template: `<dl class="details">
    @for (f of fields(); track f.key) {
      @if (f.type !== 'password') {
        <div>
          <dt>{{ f.label }}</dt>
          <dd>{{ display(f) }}</dd>
        </div>
      }
    }
  </dl>`,
})
export class RecordDetails {
  readonly row = input.required<Row>();
  readonly fields = input.required<Field[]>();
  readonly store = inject(MockStore);
  display(f: Field) {
    const v = this.row()[f.key];
    return v === null || v === undefined || v === ''
      ? '—'
      : f.relation
        ? this.store.label(f.relation, v)
        : typeof v === 'boolean'
          ? v
            ? 'Sí'
            : 'No'
          : String(v);
  }
}
