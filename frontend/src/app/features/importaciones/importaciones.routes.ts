import { Routes } from '@angular/router';
import { permissionGuard } from '../../core/guards/access';

export const routes: Routes = [
  { path: '', pathMatch: 'full', redirectTo: 'excel-abogado' },
  {
    path: 'excel-abogado',
    title: 'Excel del abogado',
    canActivate: [permissionGuard],
    loadComponent: () => import('./excel-abogado').then((m) => m.ExcelAbogado),
  },
  {
    path: 'revision',
    title: 'Revisión de migración',
    canActivate: [permissionGuard],
    loadComponent: () => import('./revision-migracion').then((m) => m.RevisionMigracion),
  },
];
