import { Routes } from '@angular/router';
import { pendingEditGuard } from '../../core/guards/pending-edit';
export const routes: Routes = [
  { path: '', loadComponent: () => import('./juzgados-page').then((m) => m.JuzgadosPage) },
  {
    path: 'nuevo',
    canDeactivate: [pendingEditGuard],
    loadComponent: () => import('../catalogos/catalogo-editor').then((m) => m.CatalogoEditor),
    data: { catalog: 'juzgados' },
  },
  {
    path: ':id/editar',
    canDeactivate: [pendingEditGuard],
    loadComponent: () => import('../catalogos/catalogo-editor').then((m) => m.CatalogoEditor),
    data: { catalog: 'juzgados' },
  },
];
