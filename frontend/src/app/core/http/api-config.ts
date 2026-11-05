import { InjectionToken } from '@angular/core';
import { environment } from '../../../environments/environment';

export const API_BASE_URL = new InjectionToken<string>('API_BASE_URL', {
  providedIn: 'root',
  factory: () => environment.apiBaseUrl,
});

export function apiUrl(base: string, path: string): string {
  return `${base.replace(/\/+$/, '')}/${path.replace(/^\/+/, '')}`;
}

// Compare parsed origins and path boundaries, never string prefixes alone.
export function isApiRequest(url: string, base: string): boolean {
  const origin = globalThis.location.origin;
  const api = new URL(base, origin);
  const request = new URL(url, origin);
  return request.origin === api.origin &&
    (request.pathname === api.pathname.replace(/\/+$/, '') ||
      request.pathname.startsWith(`${api.pathname.replace(/\/+$/, '')}/`));
}
