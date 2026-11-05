import { HttpErrorResponse, HttpInterceptorFn } from '@angular/common/http';
import { inject } from '@angular/core';
import { catchError, throwError } from 'rxjs';
import { Session } from '../services/session';
import { API_BASE_URL, apiUrl, isApiRequest } from './api-config';

export const sessionInterceptor: HttpInterceptorFn = (request, next) => {
  const base = inject(API_BASE_URL);
  if (!isApiRequest(request.url, base)) return next(request);
  const path = new URL(request.url, globalThis.location.origin).pathname.replace(/\/+$/, '');
  if (
    ['auth/login', 'auth/logout', 'auth/csrf'].some(
      (route) => path === new URL(apiUrl(base, route), globalThis.location.origin).pathname,
    )
  )
    return next(request);
  const session = inject(Session);
  const revision = session.revision();
  if (session.tokenExpired()) {
    session.invalidateIfCurrent(revision);
    return throwError(() => new HttpErrorResponse({ status: 401, statusText: 'Unauthorized' }));
  }
  return next(request).pipe(
    catchError((error: unknown) => {
      if (error instanceof HttpErrorResponse && error.status === 401)
        session.invalidateIfCurrent(revision);
      return throwError(() => error);
    }),
  );
};
