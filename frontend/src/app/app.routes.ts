import { Routes } from '@angular/router';
import { adminGuard, authGuard, guestGuard, permissionGuard } from './core/guards/access';
const featureRoutes: Routes = [
  { path: '', pathMatch: 'full', redirectTo: 'dashboard' },
  {
    path: 'login',
    title: 'Inicio de sesión',
    loadComponent: () => import('./features/auth/login').then((m) => m.Login),
  },
  {
    path: 'dashboard',
    title: 'Resumen',
    loadComponent: () => import('./features/dashboard/dashboard').then((m) => m.Dashboard),
  },
  {
    path: 'panel-control',
    title: 'Panel de control',
    loadComponent: () =>
      import('./features/auxiliary/integration-page').then((m) => m.IntegrationPage),
    data: { integrationSection: 'Panel de control' },
  },
  {
    path: 'sucursales',
    title: 'Sucursales',
    loadChildren: () => import('./features/sucursales/sucursales.routes').then((m) => m.routes),
  },
  {
    path: 'roles',
    title: 'Roles',
    loadChildren: () => import('./features/roles/roles.routes').then((m) => m.routes),
  },
  {
    path: 'grupos',
    title: 'Grupos',
    loadChildren: () => import('./features/grupos/grupos.routes').then((m) => m.routes),
  },
  {
    path: 'estados',
    title: 'Estados',
    loadChildren: () => import('./features/estados/estados.routes').then((m) => m.routes),
  },
  {
    path: 'juzgados',
    title: 'Juzgados',
    loadChildren: () => import('./features/juzgados/juzgados.routes').then((m) => m.routes),
  },
  {
    path: 'oficiales',
    title: 'Oficiales',
    loadChildren: () => import('./features/oficiales/oficiales.routes').then((m) => m.routes),
  },
  {
    path: 'tipos-juicio',
    title: 'Tipos de juicio',
    loadChildren: () => import('./features/tipos-juicio/tipos-juicio.routes').then((m) => m.routes),
  },
  {
    path: 'tipos-garantia',
    title: 'Tipos de garantía',
    loadChildren: () =>
      import('./features/tipos-garantia/tipos-garantia.routes').then((m) => m.routes),
  },
  {
    path: 'usuarios',
    title: 'Usuarios',
    canActivate: [adminGuard],
    loadChildren: () => import('./features/usuarios/usuarios.routes').then((m) => m.routes),
  },
  {
    path: 'casos',
    title: 'Casos',
    loadChildren: () => import('./features/casos/casos.routes').then((m) => m.routes),
  },
  {
    path: 'demandados',
    title: 'Demandados',
    loadChildren: () => import('./features/demandados/demandados.routes').then((m) => m.routes),
  },
  {
    path: 'actuaciones',
    title: 'Actuaciones',
    loadChildren: () => import('./features/actuaciones/actuaciones.routes').then((m) => m.routes),
  },
  {
    path: 'documentos',
    title: 'Documentos',
    loadChildren: () => import('./features/documentos/documentos.routes').then((m) => m.routes),
  },
  {
    path: 'categorias-documentos',
    title: 'Categorías de documento',
    loadChildren: () =>
      import('./features/categorias-documentos/categorias-documentos.routes').then((m) => m.routes),
  },
  {
    path: 'auditoria',
    canActivate: [adminGuard],
    loadChildren: () => import('./features/auditoria/auditoria.routes').then((m) => m.routes),
  },
  {
    path: 'acceso-denegado',
    title: 'Acceso denegado',
    loadComponent: () => import('./features/auxiliary/message-page').then((m) => m.MessagePage),
    data: {
      title: 'Acceso denegado',
      message: 'Su usuario no tiene permiso para acceder a esta sección.',
    },
  },
  {
    path: '**',
    title: 'Página no encontrada',
    loadComponent: () => import('./features/auxiliary/message-page').then((m) => m.MessagePage),
    data: { title: 'Página no encontrada', message: 'La dirección solicitada no existe.' },
  },
];

export const routes: Routes = featureRoutes.map((route) =>
  route.redirectTo
    ? route
    : route.path === 'login'
      ? { ...route, canActivate: [guestGuard] }
      : {
          ...route,
          canActivate: [authGuard, permissionGuard, ...(route.canActivate ?? [])],
          canActivateChild: [authGuard, permissionGuard],
        },
);
