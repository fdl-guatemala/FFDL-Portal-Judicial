import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { vi } from 'vitest';
import { Session } from '../../core/services/session';
import { TestSession } from '../../core/services/session.testing';
import { UsuariosListComponent } from './usuarios-list';

describe('Filtros y selector de Usuarios y permisos', () => {
  let http: HttpTestingController;

  beforeEach(() => {
    TestBed.configureTestingModule({
      providers: [provideRouter([]), provideHttpClient(), provideHttpClientTesting(),
        { provide: Session, useExisting: TestSession }],
    });
    http = TestBed.inject(HttpTestingController);
    TestBed.inject(TestSession).select(1);
  });

  afterEach(() => {
    http.verify();
    vi.restoreAllMocks();
    vi.unstubAllGlobals();
  });

  function render() {
    const fixture = TestBed.createComponent(UsuariosListComponent);
    fixture.detectChanges();
    http.expectOne('/api/sucursales').flush([{ id: 1, codigo: 'A', nombre: 'Sucursal A' }]);
    http.expectOne('/api/roles').flush([{ id: 1, nombre: 'Admin' }, { id: 2, nombre: 'Asistente' }]);
    http.expectOne('/api/usuarios').flush([
      { id: 1, nombre: 'Cuenta global', correo: 'global@example.test', rolId: 1, sucursalId: null, activo: true, version: 0 },
      { id: 2, nombre: 'Cuenta local', correo: 'local@example.test', rolId: 2, sucursalId: 1, activo: true, version: 0 },
    ]);
    fixture.detectChanges();
    return fixture;
  }

  it('conserva búsqueda, rol y sucursal sin nuevas solicitudes HTTP', () => {
    const fixture = render();
    const root: HTMLElement = fixture.nativeElement;
    const search = root.querySelector<HTMLInputElement>('.filter-grid input')!;
    search.value = 'local';
    search.dispatchEvent(new Event('input'));
    const selects = root.querySelectorAll<HTMLSelectElement>('.filter-grid select');
    fixture.componentInstance.page.set(3);
    selects[0].value = '2';
    selects[0].dispatchEvent(new Event('change'));
    expect(fixture.componentInstance.page()).toBe(1);
    fixture.componentInstance.page.set(3);
    selects[1].value = '1';
    selects[1].dispatchEvent(new Event('change'));
    expect(fixture.componentInstance.page()).toBe(1);
    expect(root.querySelector('.filter-button')).toBeNull();
    fixture.detectChanges();
    expect(fixture.componentInstance.filtered().map(user => user.id)).toEqual([2]);
    expect(root.querySelector('tbody')?.textContent).toContain('Cuenta local');
    expect(root.querySelector('tbody')?.textContent).not.toContain('Cuenta global');
    search.value = '';
    search.dispatchEvent(new Event('input'));
    selects[0].value = '';
    selects[0].dispatchEvent(new Event('change'));
    selects[1].value = '';
    selects[1].dispatchEvent(new Event('change'));
    fixture.detectChanges();
    expect(fixture.componentInstance.filtered()).toHaveLength(2);
  });

  it('interrumpe la deformación al alternar rápido y no anima la pestaña ya activa', () => {
    const fixture = render();
    const root: HTMLElement = fixture.nativeElement;
    const nav = root.querySelector<HTMLElement>('.section-tabs')!;
    const media = Object.assign(new EventTarget(), { matches: false });
    vi.stubGlobal('matchMedia', vi.fn(() => media));
    vi.spyOn(window, 'getComputedStyle').mockReturnValue({
      getPropertyValue: () => '1.01 1',
    } as unknown as CSSStyleDeclaration);
    const animations: Animation[] = [];
    nav.animate = vi.fn(() => {
      const animation = Object.assign(new EventTarget(), { cancel: vi.fn() }) as unknown as Animation;
      animations.push(animation);
      return animation;
    });
    const tabs = root.querySelectorAll<HTMLButtonElement>('.tab');
    expect(nav.animate).not.toHaveBeenCalled();
    tabs[0].click();
    expect(nav.animate).not.toHaveBeenCalled();
    for (let index = 0; index < 6; index++) {
      tabs[index % 2 === 0 ? 1 : 0].click();
      fixture.detectChanges();
    }
    expect(nav.animate).toHaveBeenCalledTimes(6);
    expect(animations[0].cancel).toHaveBeenCalled();
    expect(nav.classList.contains('roles-active')).toBe(false);
    expect(nav.animate).toHaveBeenLastCalledWith(expect.arrayContaining([
      { scale: '1.01 1', offset: 0 }, { scale: '1 1', offset: 1 },
    ]), expect.objectContaining({ duration: 260, pseudoElement: '::before' }));
    media.matches = true;
    media.dispatchEvent(new Event('change'));
    expect(animations[5].cancel).toHaveBeenCalled();
    tabs[1].click();
    fixture.detectChanges();
    expect(nav.animate).toHaveBeenCalledTimes(6);
    expect(nav.classList.contains('roles-active')).toBe(true);
  });

  it('sincroniza indicador, sección y aria-current en ambas direcciones', () => {
    const fixture = render();
    const root: HTMLElement = fixture.nativeElement;
    const tabs = root.querySelectorAll<HTMLButtonElement>('.tab');
    const nav = root.querySelector('.section-tabs')!;
    expect(nav.classList.contains('roles-active')).toBe(false);
    tabs[1].click();
    fixture.detectChanges();
    expect(nav.classList.contains('roles-active')).toBe(true);
    expect(tabs[1].getAttribute('aria-current')).toBe('page');
    expect(tabs[0].getAttribute('aria-current')).toBeNull();
    expect(root.querySelector('.roles-panel')).not.toBeNull();
    tabs[0].click();
    fixture.detectChanges();
    expect(nav.classList.contains('roles-active')).toBe(false);
    expect(tabs[0].getAttribute('aria-current')).toBe('page');
    expect(tabs[1].getAttribute('aria-current')).toBeNull();
    expect(root.querySelector('.filter-grid')).not.toBeNull();
  });
});
