import { Routes } from '@angular/router';

export const routes: Routes = [
  {
    path: '',
    title: 'Auditoría',
    loadComponent: () => import('./audit-list').then((m) => m.AuditList),
  },
  {
    path: 'exportaciones',
    title: 'Auditoría de exportaciones',
    loadComponent: () => import('./audit-exports').then((m) => m.AuditExports),
  },
  {
    path: ':id',
    title: 'Detalle de auditoría',
    loadComponent: () => import('./audit-detail').then((m) => m.AuditDetail),
  },
];
