import { Component, input } from '@angular/core';
@Component({
  selector: 'app-message',
  template: `@if (text()) {
    <p [attr.role]="error() ? 'alert' : 'status'" class="message">{{ text() }}</p>
  }`,
})
export class Message {
  readonly text = input('');
  readonly error = input(false);
}
