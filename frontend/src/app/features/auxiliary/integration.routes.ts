import { Routes } from '@angular/router';

// Keep the existing paths and their parent permission guards. Never consume record IDs here.
export function integrationRoutes(
  section: { title: string },
  paths = ['', 'nuevo', ':id/editar', ':id'],
): Routes {
  return paths.map((path) => ({
    path,
    title: section.title,
    loadComponent: () => import('./integration-page').then((m) => m.IntegrationPage),
    data: { integrationSection: section.title },
  }));
}
