import { Routes } from '@angular/router';
import { pendingEditGuard } from '../../core/guards/pending-edit';

export const routes: Routes = [
  {
    path: '',
    title: 'Actuaciones',
    loadComponent: () => import('./actuaciones-list').then((m) => m.ActuacionesList),
  },
  {
    path: 'nuevo',
    title: 'Registrar actuación',
    loadComponent: () => import('./actuacion-page').then((m) => m.ActuacionPage),
    canDeactivate: [pendingEditGuard],
  },
  {
    path: ':id/editar',
    title: 'Editar actuación',
    loadComponent: () => import('./actuacion-page').then((m) => m.ActuacionPage),
    data: { editing: true },
    canDeactivate: [pendingEditGuard],
    runGuardsAndResolvers: 'paramsChange',
  },
  {
    path: ':id',
    title: 'Detalle de actuación',
    loadComponent: () => import('./actuacion-detail').then((m) => m.ActuacionDetail),
  },
];
