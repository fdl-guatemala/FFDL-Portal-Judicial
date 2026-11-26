import { Routes } from '@angular/router';

const loadComponent = () => import('./legacy-lotes').then((m) => m.LegacyLotes);

export const routes: Routes = [
  { path: '', pathMatch: 'full', title: 'Mis lotes financieros', loadComponent },
  { path: ':id', title: 'Resumen del lote financiero', loadComponent },
];
