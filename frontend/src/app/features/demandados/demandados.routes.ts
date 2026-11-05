import { Routes } from '@angular/router';
import { feature } from './demandados.config';
import { pendingEditGuard } from '../../core/guards/pending-edit';
import { integrationRoutes } from '../auxiliary/integration.routes';
export const routes: Routes = [
  ...integrationRoutes(feature, ['', 'nuevo']),
  {
    path: ':id/editar',
    loadComponent: () => import('../casos/edicion/record-editor').then((m) => m.RecordEditor),
    data: { individual: true },
    canDeactivate: [pendingEditGuard],
  },
  {
    path: ':id',
    loadComponent: () => import('./defendant-detail').then((m) => m.DefendantDetail),
    data: { feature, individual: true },
    canDeactivate: [pendingEditGuard],
    runGuardsAndResolvers: 'paramsOrQueryParamsChange',
  },
];
