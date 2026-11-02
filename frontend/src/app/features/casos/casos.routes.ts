import { Routes } from '@angular/router';
import { feature } from './casos.config';
export const routes: Routes = [
  {
    path: '',
    loadComponent: () => import('./case-summary').then((m) => m.CaseSummary),
    data: { feature },
  },
  {
    path: 'nuevo',
    loadComponent: () =>
      import('../../components/entity-form/entity-form').then((m) => m.EntityForm),
    data: { feature },
  },
  {
    path: ':id/editar',
    loadComponent: () =>
      import('../../components/entity-form/entity-form').then((m) => m.EntityForm),
    data: { feature },
  },
  {
    path: ':id',
    loadComponent: () => import('./case-detail').then((m) => m.CaseDetail),
    data: { feature },
  },
];
