import { Location } from '@angular/common';
import { provideLocationMocks } from '@angular/common/testing';
import { Component } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { Router, provideRouter } from '@angular/router';
import { vi } from 'vitest';
import { Session } from '../../core/services/session';
import { TestSession } from '../../core/services/session.testing';
import { Sidebar } from './sidebar';

@Component({ template: '' })
class Page {}

describe('Desplegable de Catálogo judicial', () => {
  beforeEach(() => {
    TestBed.configureTestingModule({ providers: [provideRouter([{ path: '**', component: Page }]),
      provideLocationMocks(), { provide: Session, useExisting: TestSession }] });
    TestBed.inject(TestSession).select(1);
    vi.stubGlobal('matchMedia', vi.fn(() => ({ matches: true })));
  });
  afterEach(() => { vi.restoreAllMocks(); vi.unstubAllGlobals(); });

  function render() {
    const fixture = TestBed.createComponent(Sidebar);
    fixture.detectChanges();
    const root: HTMLElement = fixture.nativeElement;
    const button = root.querySelector<HTMLButtonElement>('[aria-controls="sidebar-catalogs"]')!;
    const menu = root.querySelector<HTMLUListElement>('#sidebar-catalogs')!;
    const group = button.closest<HTMLElement>('.catalog-group')!;
    const pointer = (name: string, type = 'mouse') => {
      group.dispatchEvent(Object.assign(new Event(name), { pointerType: type }));
      fixture.detectChanges();
    };
    return { fixture, root, button, menu, group, pointer };
  }

  it('agrupa los seis destinos sin enlaces duplicados y conserva Auditoría', () => {
    const { root, button, menu } = render();
    expect(button.textContent).toContain('Catálogo judicial');
    expect(button.type).toBe('button');
    expect(button.getAttribute('aria-controls')).toBe(menu.id);
    expect(menu.hidden).toBe(true);
    const paths = ['estados', 'tipos-juicio', 'tipos-garantia', 'oficiales', 'juzgados', 'categorias-documentos'];
    expect(Array.from(menu.querySelectorAll('a')).map(link => link.getAttribute('href')))
      .toEqual(paths.map(path => '/' + path));
    for (const path of paths) expect(root.querySelectorAll(`a[href="/${path}"]`)).toHaveLength(1);
    expect(root.querySelectorAll('a[href="/auditoria"]')).toHaveLength(1);
  });

  it('abre temporalmente con cursor, fija con clic y permite contraer aun bajo el cursor', () => {
    const { fixture, button, menu, pointer } = render();
    pointer('pointerenter'); expect(menu.hidden).toBe(false);
    pointer('pointerleave'); expect(menu.hidden).toBe(true);
    pointer('pointerenter'); button.click(); fixture.detectChanges();
    pointer('pointerleave'); expect(menu.hidden).toBe(false);
    pointer('pointerenter'); button.click(); fixture.detectChanges();
    expect(menu.hidden).toBe(true);
    pointer('pointerenter'); expect(menu.hidden).toBe(true);
    pointer('pointerleave'); pointer('pointerenter'); expect(menu.hidden).toBe(false);
  });

  it('en táctil abre con clic y no depende de hover', () => {
    const { fixture, menu, pointer, button } = render();
    pointer('pointerenter', 'touch'); expect(menu.hidden).toBe(true);
    button.click(); fixture.detectChanges(); expect(menu.hidden).toBe(false);
    button.click(); fixture.detectChanges(); expect(menu.hidden).toBe(true);
  });

  it('conserva abierto al enfocar enlaces y Escape cierra y devuelve el foco', () => {
    const { fixture, button, menu, pointer } = render();
    pointer('pointerenter');
    const link = menu.querySelector<HTMLAnchorElement>('a')!;
    link.focus(); fixture.detectChanges();
    pointer('pointerleave'); expect(menu.hidden).toBe(false);
    const escape = new KeyboardEvent('keydown', { key: 'Escape', bubbles: true, cancelable: true });
    link.dispatchEvent(escape); fixture.detectChanges();
    expect(escape.defaultPrevented).toBe(true);
    expect(menu.hidden).toBe(true);
    expect(document.activeElement).toBe(button);
    expect(button.getAttribute('aria-expanded')).toBe('false');
  });

  it('reconoce acceso directo y formularios, permite contraer y sigue Atrás/Adelante', async () => {
    const router = TestBed.inject(Router);
    router.setUpLocationChangeListener();
    await router.navigateByUrl('/oficiales/8/editar?origen=directo');
    const { fixture, root, button, menu } = render();
    await fixture.whenStable();
    expect(menu.hidden).toBe(false);
    expect(button.classList.contains('active')).toBe(true);
    expect(menu.querySelector('[aria-current="page"]')?.getAttribute('href')).toBe('/oficiales');
    button.click(); fixture.detectChanges(); expect(menu.hidden).toBe(true);
    await router.navigateByUrl('/juzgados/nuevo'); fixture.detectChanges();
    await fixture.whenStable();
    expect(menu.hidden).toBe(false);
    expect(menu.querySelector('[aria-current="page"]')?.getAttribute('href')).toBe('/juzgados');
    TestBed.inject(Location).back();
    await vi.waitFor(() => expect(router.url).toContain('/oficiales/8/editar'));
    fixture.detectChanges();
    await fixture.whenStable();
    expect(menu.querySelector('[aria-current="page"]')?.getAttribute('href')).toBe('/oficiales');
    TestBed.inject(Location).forward();
    await vi.waitFor(() => expect(router.url).toBe('/juzgados/nuevo'));
    fixture.detectChanges();
    await router.navigateByUrl('/estados-ajenos'); fixture.detectChanges();
    expect(root.querySelector('.catalog-toggle.active')).toBeNull();
    expect(menu.hidden).toBe(true);
  });

  it('solo muestra enlaces autorizados y oculta el grupo sin destinos accesibles', () => {
    const session = TestBed.inject(TestSession);
    vi.spyOn(session, 'canVisit').mockImplementation(path =>
      session.authenticated() && path !== '/categorias-documentos' && path !== '/usuarios' && path !== '/auditoria');
    const { fixture, root, menu } = render();
    expect(menu.querySelectorAll('a')).toHaveLength(5);
    expect(root.querySelector('a[href="/categorias-documentos"]')).toBeNull();
    session.authenticated.set(false); fixture.detectChanges();
    expect(root.querySelector('.catalog-group')).toBeNull();
  });

  it('abre Importaciones, marca la hija activa y devuelve el foco con Escape', async () => {
    const session = TestBed.inject(TestSession);
    const anterior = session.canVisit.bind(session);
    vi.spyOn(session, 'canVisit').mockImplementation(path =>
      path.startsWith('/importaciones/')
        ? session.authenticated() && session.admin() && !session.readOnly()
        : anterior(path));
    const { fixture, root } = render();
    const menu = root.querySelector<HTMLUListElement>('#sidebar-imports')!;
    const button = root.querySelector<HTMLButtonElement>('[aria-controls="sidebar-imports"]')!;
    expect(menu.hidden).toBe(true);
    button.click();
    fixture.detectChanges();
    expect(button.getAttribute('aria-expanded')).toBe('true');
    const router = TestBed.inject(Router);
    await router.navigateByUrl('/importaciones/revision');
    fixture.detectChanges();
    await fixture.whenStable();
    const activa = menu.querySelector<HTMLAnchorElement>('[aria-current="page"]')!;
    expect(activa.getAttribute('href')).toBe('/importaciones/revision');
    activa.focus();
    activa.dispatchEvent(new KeyboardEvent('keydown', { key: 'Escape', bubbles: true }));
    fixture.detectChanges();
    expect(menu.hidden).toBe(true);
    expect(document.activeElement).toBe(button);
    await router.navigateByUrl('/importaciones/excel-abogado');
    fixture.detectChanges();
    expect(menu.hidden).toBe(false);
    session.readOnly.set(true);
    fixture.detectChanges();
    expect(root.querySelector('#sidebar-imports')).toBeNull();
  });

  it('muestra solo Excel del abogado cuando el acceso está limitado a esa ruta', () => {
    const session = TestBed.inject(TestSession);
    const anterior = session.canVisit.bind(session);
    vi.spyOn(session, 'canVisit').mockImplementation(path => path.startsWith('/importaciones/')
      ? path === '/importaciones/excel-abogado' && session.authenticated()
      : anterior(path));
    const { root } = render();
    expect(root.querySelector('#sidebar-imports a[href="/importaciones/excel-abogado"]')).not.toBeNull();
    expect(root.querySelector('#sidebar-imports a[href="/importaciones/revision"]')).toBeNull();
  });
});
