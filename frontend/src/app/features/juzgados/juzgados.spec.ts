import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { RouterTestingHarness } from '@angular/router/testing';
import { Session } from '../../core/services/session';
import { TestSession } from '../../core/services/session.testing';
import { JuzgadosPage } from './juzgados-page';
import { CatalogoEditor } from '../catalogos/catalogo-editor';
describe('Catálogo real de Juzgados', () => {
  beforeEach(() =>
    TestBed.configureTestingModule({
      providers: [
        provideRouter([
          { path: 'juzgados', component: JuzgadosPage },
          { path: 'juzgados/nuevo', component: CatalogoEditor, data: { catalog: 'juzgados' } },
        ]),
        provideHttpClient(),
        provideHttpClientTesting(),
        { provide: Session, useExisting: TestSession },
      ],
    }),
  );
  afterEach(() => TestBed.inject(HttpTestingController).verify());
  it('consulta, busca y ofrece las acciones de Admin', () => {
    const fixture = TestBed.createComponent(JuzgadosPage);
    fixture.detectChanges();
    TestBed.inject(HttpTestingController)
      .expectOne('/api/juzgados')
      .flush([
        { id: 8, nombre: 'Juzgado Civil' },
        { id: 9, nombre: 'Juzgado de Paz' },
      ]);
    fixture.detectChanges();
    fixture.componentInstance.query.set('Civil');
    fixture.detectChanges();
    expect(fixture.componentInstance.filtered()).toHaveLength(1);
    // Creation now belongs to the persistent shell (covered by catalogos-shell.spec).
    expect(fixture.nativeElement.querySelector('app-catalogos-header')).toBeNull();
    expect(fixture.nativeElement.querySelector('a[href*="editar"]')).toBeTruthy();
    expect(fixture.nativeElement.textContent).toContain('Eliminar');
  });
  for (const rol of ['Admin', 'Asistente', 'Asesor legal']) {
    it('crea desde el formulario compartido como ' + rol, async () => {
      const session = TestBed.inject(TestSession);
      session.profile.set({ ...session.profile(), rol, sucursalId: 1 });
      const harness = await RouterTestingHarness.create();
      const editor = await harness.navigateByUrl('/juzgados/nuevo', CatalogoEditor);
      expect(editor.info().max).toBe(150);
      editor.name.set('Juzgado real');
      editor.save(new Event('submit'));
      const http = TestBed.inject(HttpTestingController);
      const request = http.expectOne('/api/juzgados');
      expect(request.request.method).toBe('POST');
      request.flush({ id: 8, nombre: 'Juzgado real' });
      await vi.waitFor(() =>
        expect(
          http.match('/api/juzgados').map((request) => {
            request.flush([]);
            return request.request.method;
          }),
        ).toEqual(['GET']),
      );
    });
  }
});
