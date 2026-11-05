import { Routes } from '@angular/router';
import { feature } from './casos.config';
import { pendingEditGuard } from '../../core/guards/pending-edit';
export const routes: Routes = [
  {
    path: 'registrados/:casoId/demandados/:demandadoId/editar',
    loadComponent: () => import('./edicion/record-editor').then((m) => m.RecordEditor),
    data: { individual: true },
    canDeactivate: [pendingEditGuard],
    runGuardsAndResolvers: 'paramsChange',
  },
  {
    path: 'registrados/:id/editar',
    loadComponent: () => import('./edicion/record-editor').then((m) => m.RecordEditor),
    canDeactivate: [pendingEditGuard],
    runGuardsAndResolvers: 'paramsChange',
  },
  {
    path: '',
    loadComponent: () => import('./case-summary').then((m) => m.CaseSummary),
    data: { feature },
  },
  {
    path: 'nuevo',
    loadComponent: () => import('./registro/registro').then((m) => m.Registro),
    data: { feature },
  },
  {
    path: 'registrados/:id',
    loadComponent: () => import('./registro/registrado').then((m) => m.Registrado),
    canDeactivate: [pendingEditGuard],
    runGuardsAndResolvers: 'paramsOrQueryParamsChange',
  },
  {
    path: ':id/editar',
    redirectTo: 'registrados/:id/editar',
    pathMatch: 'full',
  },
  {
    path: ':id',
    loadComponent: () => import('./case-detail').then((m) => m.CaseDetail),
    data: { feature },
    canDeactivate: [pendingEditGuard],
    runGuardsAndResolvers: 'paramsOrQueryParamsChange',
  },
];
