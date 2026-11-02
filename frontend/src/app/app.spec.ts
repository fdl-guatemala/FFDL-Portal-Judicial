import { TestBed } from '@angular/core/testing';
import { Router, provideRouter } from '@angular/router';
import { App } from './app';
import { routes } from './app.routes';
import { MockStore } from './core/services/mock-store';
import { Session } from './core/services/session';
import { EntityForm } from './components/entity-form/entity-form';
import { RouterTestingHarness } from '@angular/router/testing';
import { CaseDetail } from './features/casos/case-detail';
import { CaseSummary } from './features/casos/case-summary';
import { DefendantDetail } from './features/demandados/defendant-detail';

describe('Navegación del prototipo', () => {
  beforeEach(() => TestBed.configureTestingModule({ providers: [provideRouter(routes)] }));
  it('navega del resumen al caso, ficha individual, historial y documentos', async () => {
    const harness = await RouterTestingHarness.create();
    const summary = await harness.navigateByUrl('/casos', CaseSummary);
    summary.query.set('Persona de ejemplo A');
    harness.detectChanges();
    expect(summary.filtered().map((c) => c.id)).toEqual([1]);
    summary.query.set('');
    summary.size.set(1);
    expect(summary.rows().length).toBe(1);
    summary.page.set(2);
    expect(summary.rows()[0].id).toBe(2);
    await harness.navigateByUrl('/casos/1?tab=demandados', CaseDetail);
    const link =
      harness.routeNativeElement?.querySelector<HTMLAnchorElement>('a[href="/demandados/1"]');
    expect(link).toBeTruthy();
    const detail = await harness.navigateByUrl(link!.getAttribute('href')!, DefendantDetail);
    expect(detail.history().map((a) => a.id)).toEqual([2, 1]);
    expect(harness.routeNativeElement?.textContent).toContain('Documentos asociados');
    expect(harness.routeNativeElement?.querySelector('a[href="/documentos/1"]')).toBeTruthy();
    await harness.navigateByUrl('/documentos/1');
    expect(harness.routeNativeElement?.textContent).toContain('Descarga pendiente');
  });
  it('mantiene la pestaña en la URL y diferencia actuaciones generales e individuales', async () => {
    const harness = await RouterTestingHarness.create();
    await harness.navigateByUrl('/casos/1?tab=actuaciones', CaseDetail);
    expect(harness.routeNativeElement?.querySelectorAll('.timeline article').length).toBe(2);
    expect(harness.routeNativeElement?.textContent).toContain('General del expediente');
    expect(harness.routeNativeElement?.textContent).toContain('Individual');
    expect(
      harness.routeNativeElement?.querySelector('.tabs [aria-current="page"]')?.textContent,
    ).toContain('Actuaciones');
    await harness.navigateByUrl('/casos/1?tab=documentos');
    expect(harness.routeNativeElement?.querySelector('caption')?.textContent).toContain(
      'Documentos',
    );
    await harness.navigateByUrl('/casos/1?tab=demandados');
    expect(harness.routeNativeElement?.textContent).toContain('Costas procesales');
  });
  it('limita la auditoría del expediente al rol Admin y al caso seleccionado', async () => {
    const harness = await RouterTestingHarness.create();
    const detail = await harness.navigateByUrl('/casos/1?tab=auditoria', CaseDetail);
    expect(detail.active()).toBe('auditoria');
    expect(detail.auditRows().every((a) => a['registroId'] === 1)).toBe(true);
    TestBed.inject(Session).select(2);
    harness.detectChanges();
    expect(detail.tabs().some((t) => t.key === 'auditoria')).toBe(false);
    expect(detail.active()).toBe('general');
    expect(detail.auditRows()).toEqual([]);
  });
  it('muestra la navegación y el resumen en la aplicación', async () => {
    const fixture = TestBed.createComponent(App);
    await TestBed.inject(Router).navigateByUrl('/dashboard');
    await fixture.whenStable();
    expect((fixture.nativeElement as HTMLElement).querySelector('h1')?.textContent).toContain(
      'Resumen de expedientes judiciales',
    );
    const page = fixture.nativeElement as HTMLElement;
    expect(page.querySelector('app-case-summary table')).toBeTruthy();
    expect(page.querySelector('main .metrics')).toBeNull();
    expect(page.querySelector('main')?.textContent).not.toContain('Accesos rápidos');
    expect([...page.querySelectorAll('thead th')].map(th => th.textContent?.trim())).toContain('Oficial');
    expect(page.querySelector('nav a[href="/dashboard"]')?.textContent).toContain('Resumen');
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
      '/dashboard',
      '/panel-control',
      '/auditoria',
      '/auditoria/1',
      '/acceso-denegado',
      '/ruta-inexistente',
    ]) {
      await harness.navigateByUrl(url);
      expect(harness.routeNativeElement?.querySelector('h1')).toBeTruthy();
    }
  }, 20000);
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
