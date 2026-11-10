import { feature } from './sucursales.config';
import { integrationRoutes } from '../auxiliary/integration.routes';
import { adminGuard } from '../../core/guards/access';
export const routes = [
  {
    path: 'correlativos',
    canActivate: [adminGuard],
    loadComponent: () => import('./correlativos').then((m) => m.Correlativos),
  },
  ...integrationRoutes(feature),
];
