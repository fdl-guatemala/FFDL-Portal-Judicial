import { Routes } from '@angular/router';

export const routes: Routes = [
  { path: '', loadComponent: () => import('./oficiales-page').then((m) => m.OficialesPage) },
  {
    path: 'nuevo',
    loadComponent: () => import('../catalogos/catalogo-editor').then((m) => m.CatalogoEditor),
    data: { catalog: 'oficiales' },
  },
  { path: ':id/editar', redirectTo: '', pathMatch: 'full' },
  { path: ':id', redirectTo: '', pathMatch: 'full' },
];
