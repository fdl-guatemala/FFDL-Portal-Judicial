import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { Router, provideRouter } from '@angular/router';
import { RouterTestingHarness } from '@angular/router/testing';
import { routes } from '../../app.routes';
import { LEGACY_PREVIEW_ENABLED } from '../services/legacy-preview-pilot';
import { Session } from '../services/session';

describe('Acceso a Importación financiera', () => {
  for (const [role, preview, enabled, allowed, sucursalId] of [
    ['Admin', false, true, true, null],
    ['Asistente', false, true, false, null],
    ['Asistente', false, true, true, 1],
    ['Asesor legal', false, true, true, 1],
    ['Admin', true, true, false, null],
    ['Admin', false, false, false, null],
  ] as const) {
    it(`revisa acceso directo y visibilidad para ${role}, simulación=${preview}, piloto=${enabled}`, async () => {
      TestBed.configureTestingModule({
        providers: [
          provideRouter(routes),
          provideHttpClient(),
          provideHttpClientTesting(),
          { provide: LEGACY_PREVIEW_ENABLED, useValue: enabled },
        ],
      });
      const http = TestBed.inject(HttpTestingController);
      const harness = await RouterTestingHarness.create();
      const navigation = harness.navigateByUrl('/legacy-financiero');
      await vi.waitFor(() => expect(TestBed.inject(Session).recovering()).toBe(true));
      http.expectOne('/api/auth/me').flush({
        usuario: {
          id: 1,
          rol: role,
          sucursalId,
          nombre: 'Prueba',
          correo: 'demo@example.test',
        },
        expiresAt: new Date(Date.now() + 3_600_000).toISOString(),
        persistente: false,
        vistaPrevia: {
          activa: preview,
          sucursalId: null,
          disponible: true,
          rol: preview ? 'Admin' : null,
          revision: '0',
        },
      });
      await navigation;
      http
        .match('/api/sucursales/1')
        .forEach((req) => req.flush({ id: 1, codigo: 'S1', nombre: 'Sucursal sintética' }));
      expect(TestBed.inject(Router).url).toBe(allowed ? '/legacy-financiero' : '/acceso-denegado');
      expect(TestBed.inject(Session).canVisit('/legacy-financiero')).toBe(allowed);
      http.expectNone((req) => req.url.startsWith('/api/legacy/'));
      http.verify();
    });
  }
});
