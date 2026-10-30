import { inject } from '@angular/core';
import { CanActivateFn, Router } from '@angular/router';
import { Session } from '../services/session';
export const adminGuard: CanActivateFn = () =>
  inject(Session).admin() || inject(Router).createUrlTree(['/acceso-denegado']);
