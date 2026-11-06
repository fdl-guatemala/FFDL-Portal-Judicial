import { Routes } from '@angular/router';

export const routes: Routes = [
  {
    path: '',
    loadComponent: () => import('./tipos-garantia-page').then((m) => m.TiposGarantiaPage),
  },
  {
    path: 'nuevo',
    loadComponent: () => import('../catalogos/catalogo-editor').then((m) => m.CatalogoEditor),
    data: { catalog: 'tipos-garantia' },
  },
  { path: ':id/editar', redirectTo: '', pathMatch: 'full' },
  { path: ':id', redirectTo: '', pathMatch: 'full' },
];
