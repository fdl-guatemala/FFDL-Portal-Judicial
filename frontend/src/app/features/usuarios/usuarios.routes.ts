import { Routes } from '@angular/router';

export const routes: Routes = [
  {
    path: '',
    title: 'Usuarios',
    loadComponent: () => import('./usuarios-list').then((m) => m.UsuariosListComponent),
  },
  {
    path: 'nuevo',
    title: 'Nuevo usuario',
    loadComponent: () => import('./usuario-form').then((m) => m.UsuarioFormComponent),
  },
  {
    path: ':id/editar',
    title: 'Editar usuario',
    loadComponent: () => import('./usuario-form').then((m) => m.UsuarioFormComponent),
  },
];
