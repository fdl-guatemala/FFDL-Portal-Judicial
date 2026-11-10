import { Routes } from '@angular/router';
import { pendingEditGuard } from '../../core/guards/pending-edit';

export const routes: Routes = [
  { path: '', loadComponent: () => import('./tipos-juicio-page').then((m) => m.TiposJuicioPage) },
  {
    path: 'nuevo',
    canDeactivate: [pendingEditGuard],
    loadComponent: () => import('../catalogos/catalogo-editor').then((m) => m.CatalogoEditor),
    data: { catalog: 'tipos-juicio' },
  },
  {
    path: ':id/editar',
    canDeactivate: [pendingEditGuard],
    loadComponent: () => import('../catalogos/catalogo-editor').then((m) => m.CatalogoEditor),
    data: { catalog: 'tipos-juicio' },
  },
  { path: ':id', redirectTo: '', pathMatch: 'full' },
];
