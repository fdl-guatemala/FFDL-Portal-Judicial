import { Routes } from '@angular/router';
import { pendingEditGuard } from '../../core/guards/pending-edit';

export const routes: Routes = [
  { path: '', loadComponent: () => import('./categorias-documentos-page').then((m) => m.CategoriasDocumentosPage) },
  { path: 'nuevo', canDeactivate: [pendingEditGuard], loadComponent: () => import('../catalogos/catalogo-editor').then((m) => m.CatalogoEditor), data: { catalog: 'categorias-documentos' } },
  { path: ':id/editar', canDeactivate: [pendingEditGuard], loadComponent: () => import('../catalogos/catalogo-editor').then((m) => m.CatalogoEditor), data: { catalog: 'categorias-documentos' } },
  { path: ':id', redirectTo: '', pathMatch: 'full' },
];
