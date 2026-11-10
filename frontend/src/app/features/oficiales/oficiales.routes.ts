import { Routes } from '@angular/router';
import { pendingEditGuard } from '../../core/guards/pending-edit';

export const routes: Routes = [
  { path: '', loadComponent: () => import('./oficiales-page').then((m) => m.OficialesPage) },
  {
    path: 'nuevo',
    canDeactivate: [pendingEditGuard],
    loadComponent: () => import('../catalogos/catalogo-editor').then((m) => m.CatalogoEditor),
    data: { catalog: 'oficiales' },
  },
  {
    path: ':id/editar',
    canDeactivate: [pendingEditGuard],
    loadComponent: () => import('../catalogos/catalogo-editor').then((m) => m.CatalogoEditor),
    data: { catalog: 'oficiales' },
  },
  { path: ':id', redirectTo: '', pathMatch: 'full' },
];
