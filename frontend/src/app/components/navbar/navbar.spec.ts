import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { of } from 'rxjs';
import { Session } from '../../core/services/session';
import { Navbar } from './navbar';

const roles = [
  'Admin',
  'Asistente',
  'Asesor legal',
  'Gerente de sucursal',
  'Gerencia general',
  'Auditoria',
  'Jefe de operaciones',
];

describe('Selector de vista previa en cabecera', () => {
  beforeEach(() =>
    TestBed.configureTestingModule({
      imports: [Navbar],
      providers: [provideRouter([]), provideHttpClient(), provideHttpClientTesting()],
    }),
  );
  afterEach(() => TestBed.inject(HttpTestingController).verify());

  function header(disponible: boolean) {
    const session = TestBed.inject(Session);
    session.restore().subscribe();
    TestBed.inject(HttpTestingController)
      .expectOne('/api/auth/me')
      .flush({
        usuario: {
          id: 7,
          nombre: 'Administrador real',
          rolId: 1,
          rol: 'Admin',
          sucursalId: null,
          correo: 'test@example.test',
        },
        expiresAt: new Date(Date.now() + 3600000).toISOString(),
        persistente: false,
        vistaPrevia: {
          disponible,
          activa: false,
          rolId: null,
          rol: null,
          sucursalId: null,
          revision: '0',
        },
      });
    const fixture = TestBed.createComponent(Navbar);
    fixture.detectChanges();
    Object.defineProperty(HTMLDialogElement.prototype, 'showModal', {
      configurable: true,
      value() {},
    });
    Object.defineProperty(HTMLDialogElement.prototype, 'close', { configurable: true, value() {} });
    return { fixture, session };
  }
  it('no publica el selector cuando el servidor lo deshabilita', () => {
    const { fixture } = header(false);
    expect(fixture.nativeElement.querySelector('.change-role')).toBeNull();
    TestBed.inject(HttpTestingController).expectNone('/api/auth/preview/roles');
  });
  for (const [index, rol] of roles.entries()) {
    it('selecciona ' + rol + ' y permite salir sin sustituir identidad', () => {
      const { fixture, session } = header(true);
      const cambiar = vi.spyOn(session, 'changePreview').mockReturnValue(of(undefined));
      expect(fixture.nativeElement.querySelector('.change-role').textContent).toContain(
        'Cambiar rol — Vista previa',
      );
      fixture.componentInstance.open();
      const http = TestBed.inject(HttpTestingController);
      http
        .expectOne('/api/auth/preview/roles')
        .flush(roles.map((nombre, i) => ({ id: i + 1, nombre })));
      http.expectOne('/api/sucursales').flush([{ id: 160, codigo: '160', nombre: 'Sucursal' }]);
      fixture.detectChanges();
      expect(fixture.nativeElement.querySelectorAll('#preview-role option')).toHaveLength(7);
      const global = ['Admin', 'Gerencia general', 'Auditoria', 'Jefe de operaciones'].includes(
        rol,
      );
      fixture.componentInstance.roleId.set(index + 1);
      fixture.componentInstance.branchId.set(global ? '' : 160);
      fixture.componentInstance.submit();
      expect(cambiar).toHaveBeenCalledWith({ rolId: index + 1, sucursalId: global ? null : 160 });
      expect(session.user()?.rol).toBe('Admin');
      fixture.componentInstance.apply(null);
      expect(cambiar).toHaveBeenCalledWith(null);
    });
  }
});
