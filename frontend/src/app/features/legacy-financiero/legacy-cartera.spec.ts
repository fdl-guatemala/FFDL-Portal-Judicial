import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { of, Subject } from 'rxjs';
import { LegacyFinanciero } from './legacy-financiero';
import { Session } from '../../core/services/session';
import { SucursalApi } from '../../core/services/sucursal-api';
import { LegacyPreviewApi } from '../../core/services/legacy-preview-api';
import { LegacyPreparacionApi } from '../../core/services/legacy-preparacion-api';
import { LEGACY_PREPARATION_ENABLED } from '../../core/services/legacy-preview-pilot';

const vista = '00000000-0000-0000-0000-000000000001';
const lote = '00000000-0000-0000-0000-000000000002';

describe('M4.2 · Cartera por sucursal', () => {
  function setup(rol: string) {
    const context = new Subject<void>();
    const analyze = vi.fn().mockReturnValue(new Subject());
    const publication = new Subject<{ version: number; solicitudId: string }>();
    const publicar = vi.fn().mockReturnValue(publication);
    const api = {
      guardar: vi.fn(),
      publicacion: vi.fn().mockReturnValue(of({ sucursalId: 7, version: 2 })),
      publicar,
    };
    const list = vi
      .fn()
      .mockReturnValue(of([{ id: 7, codigo: 'S7', nombre: 'Sucursal sintética' }]));
    TestBed.configureTestingModule({
      imports: [LegacyFinanciero],
      providers: [
        provideRouter([]),
        { provide: LEGACY_PREPARATION_ENABLED, useValue: true },
        {
          provide: Session,
          useValue: {
            user: () => ({ rol, sucursalId: rol === 'Admin' ? null : 7 }),
            canVisit: () => true,
            branchLabel: () => 'Sucursal sintética',
            contextChanges: context,
          },
        },
        { provide: SucursalApi, useValue: { list } },
        { provide: LegacyPreviewApi, useValue: { analyze } },
        { provide: LegacyPreparacionApi, useValue: api },
      ],
    });
    const fixture = TestBed.createComponent(LegacyFinanciero);
    fixture.detectChanges();
    return {
      fixture,
      component: fixture.componentInstance,
      context,
      analyze,
      api,
      publicar,
      publication,
      list,
    };
  }

  it('Admin selecciona una sucursal y cambiarla descarta el análisis previo', () => {
    const { fixture, component, list, analyze } = setup('Admin');
    component.changeSource('CARTERA');
    fixture.detectChanges();
    expect(list).toHaveBeenCalledTimes(1);
    component.file.set(new File(['sintético'], 'cartera.xlsx'));
    component.analyze();
    expect(analyze).not.toHaveBeenCalled();
    component.changeBranch('7');
    component.file.set(new File(['sintético'], 'cartera.xlsx'));
    component.analyze();
    expect(analyze).toHaveBeenCalledWith(expect.any(File), { fuente: 'CARTERA', sucursalId: 7 });
    component.changeBranch('8');
    expect(component.summary()).toBeNull();
    expect(component.file()).toBeNull();
    fixture.destroy();
  });

  it('anuncia carga, ausencia de sucursales y error del catálogo', () => {
    const { fixture, component, list } = setup('Admin');
    const catalog = new Subject<[]>();
    list.mockReturnValue(catalog);
    component.changeSource('CARTERA');
    fixture.detectChanges();
    expect(fixture.nativeElement.textContent).toContain('Cargando sucursales');
    catalog.next([]);
    fixture.detectChanges();
    expect(fixture.nativeElement.textContent).toContain('No hay sucursales disponibles');
    catalog.error(new Error('Fallo sintético'));
    fixture.detectChanges();
    expect(fixture.nativeElement.textContent).toContain('No se pudieron cargar las sucursales');
    fixture.destroy();
  });

  it.each(['Asistente', 'Asesor legal'])(
    '%s ve su sucursal fija y carga exclusivamente CARTERA',
    (rol) => {
      const { fixture, component, analyze, list } = setup(rol);
      expect(fixture.nativeElement.querySelector('#legacy-source')).toBeNull();
      expect(fixture.nativeElement.querySelector('#legacy-branch').readOnly).toBe(true);
      expect(list).not.toHaveBeenCalled();
      component.file.set(new File(['sintético'], 'cartera.xlsx'));
      component.analyze();
      expect(analyze).toHaveBeenCalledWith(expect.any(File), { fuente: 'CARTERA', sucursalId: 7 });
      fixture.destroy();
    },
  );

  it('publica con versión y solicitud estables y descarta respuestas al cambiar contexto', () => {
    const { fixture, component, api, publicar, publication, context } = setup('Asistente');
    component.summary.set({
      id: vista,
      fuente: 'CARTERA',
      sucursalId: 7,
      expiresAt: new Date(Date.now() + 60000).toISOString(),
      fileValid: true,
      totalRows: 1,
      eligible: 1,
      invalid: 0,
      excluded: 0,
      warnings: 0,
      fileIssues: [],
    });
    component.receipt.set({ id: lote, creado: true, analisisId: 11 });
    component.consultarPublicacion();
    expect(api.publicacion).toHaveBeenCalledWith(7);
    component.confirmPublication();
    expect(publicar).toHaveBeenCalledWith({
      sucursalId: 7,
      loteId: lote,
      analisisId: 11,
      versionEsperada: 2,
      solicitudId: expect.any(String),
    });
    component.confirmPublication();
    expect(publicar).toHaveBeenCalledTimes(1);
    context.next();
    publication.next({ version: 3, solicitudId: 'tardía' });
    expect(component.publicada()).toBeNull();
    expect(component.receipt()).toBeNull();
    fixture.destroy();
  });
});
