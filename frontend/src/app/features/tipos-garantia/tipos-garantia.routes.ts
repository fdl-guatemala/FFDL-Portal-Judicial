import { Routes } from '@angular/router';
import { pendingEditGuard } from '../../core/guards/pending-edit';

export const routes: Routes = [
  {
    path: '',
    loadComponent: () => import('./tipos-garantia-page').then((m) => m.TiposGarantiaPage),
  },
  {
    path: 'nuevo',
    canDeactivate: [pendingEditGuard],
    loadComponent: () => import('../catalogos/catalogo-editor').then((m) => m.CatalogoEditor),
    data: { catalog: 'tipos-garantia' },
  },
  {
    path: ':id/editar',
    canDeactivate: [pendingEditGuard],
    loadComponent: () => import('../catalogos/catalogo-editor').then((m) => m.CatalogoEditor),
    data: { catalog: 'tipos-garantia' },
  },
  { path: ':id', redirectTo: '', pathMatch: 'full' },
];
