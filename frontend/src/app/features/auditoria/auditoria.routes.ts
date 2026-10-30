import { Routes } from '@angular/router';
export const routes: Routes = [
  {
    path: '',
    title: 'Auditoría',
    loadComponent: () => import('./audit-list').then((m) => m.AuditList),
  },
  {
    path: ':id',
    title: 'Detalle de auditoría',
    loadComponent: () => import('./audit-detail').then((m) => m.AuditDetail),
  },
];
