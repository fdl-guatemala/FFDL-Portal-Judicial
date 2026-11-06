import { Routes } from '@angular/router';

export const routes: Routes = [
  { path: '', loadComponent: () => import('./tipos-juicio-page').then((m) => m.TiposJuicioPage) },
  {
    path: 'nuevo',
    loadComponent: () => import('../catalogos/catalogo-editor').then((m) => m.CatalogoEditor),
    data: { catalog: 'tipos-juicio' },
  },
  { path: ':id/editar', redirectTo: '', pathMatch: 'full' },
  { path: ':id', redirectTo: '', pathMatch: 'full' },
];
