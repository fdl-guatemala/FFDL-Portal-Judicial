import { Location } from '@angular/common';
import { provideLocationMocks } from '@angular/common/testing';
import { By } from '@angular/platform-browser';
import { vi } from 'vitest';
import { CatalogoEditor } from './catalogo-editor';
import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { Router, provideRouter } from '@angular/router';
import { RouterTestingHarness } from '@angular/router/testing';
import { routes } from '../../app.routes';
import { Session } from '../../core/services/session';
import { TestSession } from '../../core/services/session.testing';

describe('Navegación persistente de catálogos', () => {
  let http: HttpTestingController;
  beforeEach(() => {
    TestBed.configureTestingModule({ providers: [provideRouter(routes), provideLocationMocks(), provideHttpClient(),
      provideHttpClientTesting(), { provide: Session, useExisting: TestSession }] });
    http = TestBed.inject(HttpTestingController);
    TestBed.inject(TestSession).select(1);
  });
  afterEach(() => { http.verify(); vi.restoreAllMocks(); });
  function flushReads() {
    for (const request of http.match(() => true)) {
      expect(request.request.method).toBe('GET');
      request.flush(/\/\d+$/.test(request.request.url) ? { id: 8, nombre: 'Original' } : [],
        { headers: { ETag: '"revision"' } });
    }
  }

  it('mantiene una única cabecera al visitar las seis URLs y al usar sus enlaces', async () => {
    const harness = await RouterTestingHarness.create('/estados');
    flushReads(); harness.detectChanges();
    const header = harness.routeNativeElement!.querySelector('app-catalogos-header');
    expect(header!.querySelector('.primary')).toBeNull();
    for (const path of ['tipos-juicio', 'tipos-garantia', 'oficiales', 'juzgados', 'categorias-documentos']) {
      const link = header!.querySelector<HTMLAnchorElement>(`a[href="/${path}"]`)!;
      link.click(); await harness.fixture.whenStable();
      flushReads(); harness.detectChanges();
      expect(TestBed.inject(Router).url).toBe('/' + path);
      expect(harness.routeNativeElement!.querySelector('app-catalogos-header')).toBe(header);
      expect(harness.routeNativeElement!.querySelectorAll('app-catalogos-header')).toHaveLength(1);
      expect(header!.querySelector('.primary')!.getAttribute('href')).toBe('/' + path + '/nuevo');
    }
  });

  it('permite entrada directa a editores y conserva canDeactivate al cancelar la salida', async () => {
    const harness = await RouterTestingHarness.create('/oficiales/8/editar');
    flushReads(); harness.detectChanges();
    const header = harness.routeNativeElement!.querySelector('app-catalogos-header')!;
    const editor = harness.routeDebugElement!.query(By.directive(CatalogoEditor)).componentInstance as CatalogoEditor;
    vi.spyOn(editor.confirm(), 'open').mockImplementation(() => undefined);
    expect(header.querySelector('.primary')).toBeNull();
    expect(header.querySelector('[aria-current="page"]')!.getAttribute('href')).toBe('/oficiales');
    const input = harness.routeNativeElement!.querySelector<HTMLInputElement>('#nombre')!;
    input.value = 'Cambio pendiente'; input.dispatchEvent(new Event('input'));
    harness.detectChanges();
    const navigation = TestBed.inject(Router).navigateByUrl('/juzgados');
    await vi.waitFor(() => expect(editor.confirm().open).toHaveBeenCalledOnce());
    harness.detectChanges();
    editor.dismissed();
    expect(await navigation).toBe(false);
    expect(TestBed.inject(Router).url).toBe('/oficiales/8/editar');
    expect(harness.routeNativeElement!.querySelector('app-catalogos-header')).toBe(header);
  });

  it('conserva Atrás y Adelante y actualiza la selección por URL', async () => {
    const harness = await RouterTestingHarness.create('/estados');
    TestBed.inject(Router).setUpLocationChangeListener();
    flushReads(); harness.detectChanges();
    const header = harness.routeNativeElement!.querySelector('app-catalogos-header');
    await harness.navigateByUrl('/oficiales'); flushReads(); harness.detectChanges();
    TestBed.inject(Location).back();
    await vi.waitFor(() => expect(TestBed.inject(Router).url).toBe('/estados'));
    await harness.fixture.whenStable();
    flushReads(); harness.detectChanges();
    expect(TestBed.inject(Router).url).toBe('/estados');
    expect(header!.querySelector('[aria-current="page"]')!.getAttribute('href')).toBe('/estados');
    TestBed.inject(Location).forward();
    await vi.waitFor(() => expect(TestBed.inject(Router).url).toBe('/oficiales'));
    await harness.fixture.whenStable();
    flushReads(); harness.detectChanges();
    expect(TestBed.inject(Router).url).toBe('/oficiales');
    expect(harness.routeNativeElement!.querySelector('app-catalogos-header')).toBe(header);
  });

  it('oculta creación para lectores y vista de solo lectura; mantiene los guards', async () => {
    const session = TestBed.inject(TestSession);
    session.profile.set({ ...session.profile(), rol: 'Auditoria', sucursalId: null });
    const harness = await RouterTestingHarness.create('/oficiales');
    flushReads(); harness.detectChanges();
    expect(harness.routeNativeElement!.querySelector('app-catalogos-header .primary')).toBeNull();
    await harness.navigateByUrl('/oficiales/nuevo'); harness.detectChanges();
    expect(TestBed.inject(Router).url).toBe('/acceso-denegado');
    session.select(1); session.readOnly.set(true);
    await harness.navigateByUrl('/juzgados'); flushReads(); harness.detectChanges();
    expect(harness.routeNativeElement!.querySelector('app-catalogos-header .primary')).toBeNull();
  });
});
