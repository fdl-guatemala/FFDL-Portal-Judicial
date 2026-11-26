import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { Router, provideRouter } from '@angular/router';
import { RouterTestingHarness } from '@angular/router/testing';
import { routes } from '../../app.routes';
import { rutaLotes } from '../models/legacy-preparacion';
import {
  LEGACY_PREPARATION_ENABLED,
  LEGACY_PREVIEW_ENABLED,
} from '../services/legacy-preview-pilot';
import { Session } from '../services/session';

describe('Rutas de preparación financiera', () => {
  it.each([
    ['Admin', false, true, true, true],
    ['Admin', false, true, false, false],
    ['Admin', false, false, true, false],
    ['Admin', true, true, true, false],
    ['Asistente', false, true, true, false],
    ['desactivado', false, true, true, false],
  ] as const)(
    'valida /me antes de cargar lotes para %s, simulación=%s, 2C=%s, preparación=%s',
    async (rol, activa, preview, enabled, allowed) => {
      TestBed.configureTestingModule({
        providers: [
          provideRouter(routes),
          provideHttpClient(),
          provideHttpClientTesting(),
          { provide: LEGACY_PREVIEW_ENABLED, useValue: preview },
          { provide: LEGACY_PREPARATION_ENABLED, useValue: enabled },
        ],
      });
      const http = TestBed.inject(HttpTestingController);
      const harness = await RouterTestingHarness.create();
      const route =
        rol === 'Asistente' ? rutaLotes + '/00000000-0000-0000-0000-000000000001' : rutaLotes;
      const navigation = harness.navigateByUrl(route);
      await vi.waitFor(() => expect(TestBed.inject(Session).recovering()).toBe(true));
      http.expectNone((req) => req.url.includes('/legacy/'));
      const me = http.expectOne('/api/auth/me');
      if (rol === 'desactivado') me.flush(null, { status: 401, statusText: 'Unauthorized' });
      else
        me.flush({
          usuario: {
            id: 1,
            rol,
            sucursalId: null,
            nombre: 'Prueba',
            correo: 'laboratorio@example.invalid',
          },
          expiresAt: new Date(Date.now() + 3600_000).toISOString(),
          persistente: false,
          vistaPrevia: {
            activa,
            disponible: true,
            rol: activa ? 'Admin' : null,
            sucursalId: null,
            revision: '0',
          },
        });
      await navigation;
      const path = TestBed.inject(Router).url.split('?')[0];
      expect(path).toBe(
        allowed ? rutaLotes : rol === 'desactivado' ? '/login' : '/acceso-denegado',
      );
      if (allowed) {
        http
          .expectOne('/api/legacy/preparaciones?page=0&size=50')
          .flush({ lotes: [], page: 0, size: 50, total: 0 });
      } else http.expectNone((req) => req.url.includes('/legacy/'));
      http.verify();
    },
  );
});
