import { Routes } from '@angular/router';

export const routes: Routes = [
  {
    path: '',
    loadComponent: () => import('./grupos-list').then((m) => m.GruposListComponent),
  },
];
