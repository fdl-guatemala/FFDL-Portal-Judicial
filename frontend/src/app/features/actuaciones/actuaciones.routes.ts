import { feature } from './actuaciones.config';
import { integrationRoutes } from '../auxiliary/integration.routes';
import { Routes } from '@angular/router';

export const routes: Routes = [
  {
    path: '',
    title: 'Actuaciones',
    loadComponent: () => import('./actuaciones-list').then((m) => m.ActuacionesList),
  },
  ...integrationRoutes(feature, ['nuevo', ':id/editar']),
  {
    path: ':id',
    title: 'Detalle de actuación',
    loadComponent: () => import('./actuacion-detail').then((m) => m.ActuacionDetail),
  },
];
