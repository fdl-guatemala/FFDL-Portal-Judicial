import { TestBed } from '@angular/core/testing';
import { Router, provideRouter } from '@angular/router';
import { App } from './app';
import { routes } from './app.routes';
import { MockStore } from './core/services/mock-store';
import { Session } from './core/services/session';
import { EntityForm } from './components/entity-form/entity-form';
import { RouterTestingHarness } from '@angular/router/testing';

describe('Navegación del prototipo', () => {
  beforeEach(() => TestBed.configureTestingModule({ providers: [provideRouter(routes)] }));
  it('muestra la navegación y el resumen en la aplicación', async () => {
    const fixture = TestBed.createComponent(App);
    await TestBed.inject(Router).navigateByUrl('/dashboard');
    await fixture.whenStable();
    expect((fixture.nativeElement as HTMLElement).querySelector('h1')?.textContent).toContain(
      'Resumen de expedientes',
    );
  });
  it('permite abrir listados, formularios y detalles de todas las funcionalidades', async () => {
    const harness = await RouterTestingHarness.create();
    for (const feature of [
      'casos',
      'demandados',
      'actuaciones',
      'documentos',
      'usuarios',
      'roles',
      'sucursales',
      'grupos',
      'estados',
      'oficiales',
      'tipos-juicio',
      'tipos-garantia',
    ]) {
      for (const suffix of ['', '/nuevo', '/1', '/1/editar']) {
        await harness.navigateByUrl('/' + feature + suffix);
        expect(harness.routeNativeElement?.querySelector('h1')).toBeTruthy();
      }
    }
    for (const url of [
      '/login',
      '/auditoria',
      '/auditoria/1',
      '/acceso-denegado',
      '/ruta-inexistente',
    ]) {
      await harness.navigateByUrl(url);
      expect(harness.routeNativeElement?.querySelector('h1')).toBeTruthy();
    }
  });
  it('rechaza formularios incompletos y guarda un caso simulado válido', async () => {
    const harness = await RouterTestingHarness.create();
    const form = await harness.navigateByUrl('/casos/nuevo', EntityForm);
    form.requestSave();
    expect(form.form.invalid).toBe(true);
    expect(form.error()).toContain('Revise');
    form.form.patchValue({
      correlativo: 10,
      fechaTrasladoJuridico: '2026-10-30',
      sucursalId: 1,
      noExpediente: 'DEMO-10',
    });
    expect(form.form.valid).toBe(true);
    form.save();
    await harness.fixture.whenStable();
    expect(
      TestBed.inject(MockStore)
        .list('casos')
        .some((c) => c['noExpediente'] === 'DEMO-10'),
    ).toBe(true);
  });
  it('dirige a acceso denegado al abrir administración con un perfil de sucursal', async () => {
    TestBed.inject(Session).select(3);
    const harness = await RouterTestingHarness.create();
    await harness.navigateByUrl('/usuarios');
    expect(TestBed.inject(Router).url).toBe('/acceso-denegado');
  });
});
