import { Routes } from '@angular/router';
import { feature } from './casos.config';
export const routes: Routes = [
  {
    path: '',
    loadComponent: () =>
      import('../../components/entity-list/entity-list').then((m) => m.EntityList),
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
