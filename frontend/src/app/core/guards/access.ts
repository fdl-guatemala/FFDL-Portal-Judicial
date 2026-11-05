import { inject } from '@angular/core';
import { CanActivateFn, Router, RouterStateSnapshot } from '@angular/router';
import { Session } from '../services/session';
import { map, of } from 'rxjs';

// Guards in the same array are subscribed together, not executed sequentially.
function authorize(state: RouterStateSnapshot, allowed: (session: Session) => boolean) {
  const session = inject(Session),
    router = inject(Router);
  return session.restore().pipe(
    map((valid) => {
      if (!valid)
        return router.createUrlTree(['/login'], { queryParams: { returnUrl: state.url } });
      return allowed(session) || router.createUrlTree(['/acceso-denegado']);
    }),
  );
}

export const authGuard: CanActivateFn = (_, state) => authorize(state, () => true);

export const guestGuard: CanActivateFn = (route) => {
  const session = inject(Session);
  const router = inject(Router);
  // Show the recoverable error without starting another request on the login redirect.
  const recovery =
    session.connectionError() && !session.recovering() ? of(session.valid()) : session.restore();
  return recovery.pipe(
    map(
      (valid) =>
        !valid || router.parseUrl(session.destination(route.queryParamMap.get('returnUrl'))),
    ),
  );
};

export const permissionGuard: CanActivateFn = (route, state) =>
  authorize(state, (session) => route.routeConfig?.path === '**' || session.canVisit(state.url));

export const adminGuard: CanActivateFn = (_, state) =>
  authorize(state, (session) => session.admin());
