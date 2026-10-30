import { Component, inject } from '@angular/core';
import { ActivatedRoute, RouterLink } from '@angular/router';
import { PageHeader } from '../../components/page-header/page-header';
@Component({
  imports: [PageHeader, RouterLink],
  template: `<app-page-header [title]="data['title']" />
    <p role="alert">{{ data['message'] }}</p>
    <a routerLink="/dashboard">Volver al resumen</a>`,
})
export class MessagePage {
  readonly data = inject(ActivatedRoute).snapshot.data;
}
