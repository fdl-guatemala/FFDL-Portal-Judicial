import { Component, computed, inject, signal } from '@angular/core';
import { ActivatedRoute, RouterLink } from '@angular/router';
import { toSignal } from '@angular/core/rxjs-interop';
import { Feature } from '../../core/models/prototype';
import { MockStore } from '../../core/services/mock-store';
import { PageHeader } from '../page-header/page-header';
import { RecordDetails } from '../record-details/record-details';
import { Message } from '../message/message';
@Component({
  imports: [RouterLink, PageHeader, RecordDetails, Message],
  template: `
    <app-page-header [title]="'Detalle de ' + feature.singular"
      ><a [routerLink]="['/', feature.key]">Volver al listado</a>
      @if (row() && store.canWrite(feature.key)) {
        <a [routerLink]="['/', feature.key, row()!.id, 'editar']">Editar</a>
      }
    </app-page-header>
    <app-message [text]="store.notice()" />
    @if (row(); as record) {
      <app-record-details [row]="record" [fields]="feature.fields" />
      @if (record['casoId']) {
        <a [routerLink]="['/casos', record['casoId']]">Ver expediente relacionado</a>
      }
      @if (feature.key === 'documentos') {
        <p>Archivo simulado: no hay un archivo almacenado.</p>
        <button type="button" (click)="download()">Descargar demostración (.txt)</button
        ><app-message [text]="message()" />
      }
    } @else {
      <app-message
        text="Registro no encontrado o fuera del alcance del perfil seleccionado."
        [error]="true"
      />
    }
  `,
})
export class EntityDetail {
  readonly store = inject(MockStore);
  private readonly route = inject(ActivatedRoute);
  readonly feature = this.route.snapshot.data['feature'] as Feature;
  private readonly params = toSignal(this.route.paramMap, {
    initialValue: this.route.snapshot.paramMap,
  });
  readonly row = computed(() => this.store.find(this.feature.key, Number(this.params().get('id'))));
  readonly message = signal('');
  download() {
    const blob = new Blob(
      [
        'SIMULACIÓN webJudicial. Este texto no contiene el archivo original.\n' +
          this.row()?.['nombre'],
      ],
      { type: 'text/plain;charset=utf-8' },
    );
    const url = URL.createObjectURL(blob);
    const link = document.createElement('a');
    link.href = url;
    link.download = 'demostracion-webJudicial.txt';
    link.click();
    URL.revokeObjectURL(url);
    this.message.set('Descarga simulada: se generó un texto de demostración.');
  }
}
