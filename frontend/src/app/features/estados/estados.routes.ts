import { Routes } from '@angular/router';

export const routes: Routes = [
  {
    path: '',
    loadComponent: () => import('./estados-page').then((m) => m.EstadosPage),
  },
  { path: 'nuevo', redirectTo: '', pathMatch: 'full' },
  { path: ':id/editar', redirectTo: '', pathMatch: 'full' },
  { path: ':id', redirectTo: '', pathMatch: 'full' },
];
