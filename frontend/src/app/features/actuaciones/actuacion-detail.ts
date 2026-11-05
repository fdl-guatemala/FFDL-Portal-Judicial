import { Component, computed, inject } from '@angular/core';
import { ActivatedRoute, RouterLink } from '@angular/router';
import { toObservable, toSignal } from '@angular/core/rxjs-interop';
import { Subject, combineLatest, of, startWith, switchMap } from 'rxjs';
import { Session } from '../../core/services/session';
import { PageHeader } from '../../components/page-header/page-header';
import { Loading } from '../../components/loading/loading';
import { Message } from '../../components/message/message';
import { ActuacionesConsulta, ActuacionVista, consultar, pendiente } from './actuaciones-consulta';
import { validId } from './actuacion-form';

@Component({
  imports: [RouterLink, PageHeader, Loading, Message],
  templateUrl: './actuacion-detail.html',
  styleUrl: './actuaciones-read.scss',
})
export class ActuacionDetail {
  private readonly route = inject(ActivatedRoute);
  private readonly api = inject(ActuacionesConsulta);
  private readonly session = inject(Session);
  private readonly params = toSignal(this.route.paramMap, {
    initialValue: this.route.snapshot.paramMap,
  });
  readonly retry = new Subject<void>();
  readonly scope = computed(() => ({
    id: this.params().get('id') ?? '',
    user: this.session.profile(),
    allowed: this.session.reader(),
  }));
  private readonly result = toSignal(
    combineLatest([toObservable(this.scope), this.retry.pipe(startWith(undefined))]).pipe(
      switchMap(([scope]) => {
        const id = Number(scope.id);
        if (!scope.allowed || !/^[1-9]\d*$/.test(scope.id) || !validId(id))
          return of({
            ...pendiente<ActuacionVista>(scope),
            loading: false,
            error: scope.allowed ? 'Identificador de actuación inválido.' : 'Acceso denegado.',
          });
        return consultar(this.api.detalle(id, scope.user), scope);
      }),
    ),
  );
  readonly state = computed(() =>
    this.result()?.scope === this.scope()
      ? this.result()!
      : pendiente<ActuacionVista>(this.scope()),
  );
}
