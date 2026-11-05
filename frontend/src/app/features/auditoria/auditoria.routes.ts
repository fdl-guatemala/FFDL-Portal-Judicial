import { integrationRoutes } from '../auxiliary/integration.routes';
export const routes = integrationRoutes({ title: 'Auditoría' }, ['', ':id']);
