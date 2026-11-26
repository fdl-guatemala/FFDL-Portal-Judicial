import { adminGuard } from '../../core/guards/access';
import { Routes } from '@angular/router';

export const routes: Routes = [
  {
    path: 'correlativos',
    canActivate: [adminGuard],
    loadComponent: () => import('./correlativos').then((m) => m.Correlativos),
  },
  {
    path: 'nuevo',
    title: 'Nueva sucursal',
    loadComponent: () => import('./sucursal-form').then((m) => m.SucursalFormComponent),
  },
  {
    path: ':id/editar',
    title: 'Editar sucursal',
    loadComponent: () => import('./sucursal-form').then((m) => m.SucursalFormComponent),
  },
  {
    path: '',
    title: 'Sucursales',
    loadComponent: () => import('./sucursales-list').then((m) => m.SucursalesListComponent),
  },
];
