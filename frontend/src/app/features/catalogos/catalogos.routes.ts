import { Routes } from '@angular/router';

export const routes: Routes = [{
  path: '',
  loadComponent: () => import('./catalogos-shell').then(m => m.CatalogosShell),
  children: [
  {
    path: 'estados',
    data: { catalogKey: 'estados' },
    title: 'Estados',
    loadChildren: () => import('../estados/estados.routes').then((m) => m.routes),
  },
  {
    path: 'juzgados',
    data: { catalogKey: 'juzgados' },
    title: 'Juzgados',
    loadChildren: () => import('../juzgados/juzgados.routes').then((m) => m.routes),
  },
  {
    path: 'oficiales',
    data: { catalogKey: 'oficiales' },
    title: 'Oficiales',
    loadChildren: () => import('../oficiales/oficiales.routes').then((m) => m.routes),
  },
  {
    path: 'tipos-juicio',
    data: { catalogKey: 'tipos-juicio' },
    title: 'Tipos de juicio',
    loadChildren: () => import('../tipos-juicio/tipos-juicio.routes').then((m) => m.routes),
  },
  {
    path: 'tipos-garantia',
    data: { catalogKey: 'tipos-garantia' },
    title: 'Tipos de garantía',
    loadChildren: () =>
      import('../tipos-garantia/tipos-garantia.routes').then((m) => m.routes),
  },
  {
    path: 'categorias-documentos',
    data: { catalogKey: 'categorias-documentos' },
    title: 'Categorías de documento',
    loadChildren: () =>
      import('../categorias-documentos/categorias-documentos.routes').then((m) => m.routes),
  },
  ],
}];
