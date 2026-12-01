import { HttpErrorResponse, HttpInterceptorFn } from '@angular/common/http';
import { inject } from '@angular/core';
import { catchError, throwError } from 'rxjs';
import { API_BASE_URL, isApiRequest } from './api-config';

const messages: Record<number, string> = {
  0: 'No se pudo conectar con la API.',
  400: 'La solicitud no es válida.',
  401: 'Se requiere autenticación válida.',
  403: 'No tiene permiso para esta operación.',
  404: 'El recurso no existe o no está disponible.',
  409: 'Hay un conflicto. Conserve sus cambios y revise el registro antes de reintentar.',
  500: 'Ocurrió un error interno en el servidor.',
};

export class ApiError extends Error {
  readonly status: number;
  constructor(readonly response: HttpErrorResponse) {
    super(ApiError.backendMessage(response) ?? messages[response.status] ?? 'No se pudo completar la solicitud.');
    this.name = 'ApiError';
    this.status = response.status;
  }

  private static backendMessage(response: HttpErrorResponse): string | null {
    if (typeof response.error === 'string' && response.error.trim()) return response.error.trim();
    if (!response.error || typeof response.error !== 'object') return null;
    for (const key of ['message', 'detail', 'error']) {
      const value = (response.error as Record<string, unknown>)[key];
      if (typeof value === 'string' && value.trim()) return value.trim();
    }
    return null;
  }
}

export function isUncertainWrite(error: unknown): boolean {
  return !(error instanceof ApiError) || error.status === 0 || error.status >= 500 ||
    (error.status >= 200 && error.status < 300);
}

export const apiErrorInterceptor: HttpInterceptorFn = (request, next) => {
  if (!isApiRequest(request.url, inject(API_BASE_URL))) return next(request);
  return next(request).pipe(catchError((error: unknown) =>
    throwError(() => error instanceof HttpErrorResponse ? new ApiError(error) : error)));
};
