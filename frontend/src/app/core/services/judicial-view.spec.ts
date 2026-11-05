import { TestBed } from '@angular/core/testing';
import { JudicialView } from './judicial-view';
import { Session } from './session';
import { TestSession } from './session.testing';
describe('Vistas judiciales', () => {
  beforeEach(() =>
    TestBed.configureTestingModule({ providers: [{ provide: Session, useExisting: TestSession }] }),
  );
  it('mantiene una fila por ID aunque existan varios demandados y correlativos repetidos', () => {
    const view = TestBed.inject(JudicialView);
    view.store.save('demandados', { casoId: 1, nombre: 'Segundo demandado de prueba' });
    view.store.save('casos', {
      correlativo: 1,
      sucursalId: 2,
      fechaTrasladoJuridico: '2026-11-02',
    });
    expect(view.summary().filter((c) => c.id === 1).length).toBe(1);
    expect(view.summary().filter((c) => c['correlativo'] === 1).length).toBe(2);
    expect(view.summary().find((c) => c.id === 1)?.['demandados']).toContain('Segundo demandado');
  });
  it('combina generales e individuales sin incluir actuaciones ni documentos de otro demandado', () => {
    const view = TestBed.inject(JudicialView);
    const other = view.store.save('demandados', { casoId: 1, nombre: 'Otra persona' });
    const action = view.store.save('actuaciones', {
      casoId: 1,
      demandadoId: other.id,
      fecha: '2026-11-02',
      descripcion: 'Exclusiva',
    });
    const doc = view.store.save('documentos', {
      casoId: 1,
      demandadoId: other.id,
      nombre: 'Otro',
      ruta: 'simulado/otro',
      tipo: 'text/plain',
      tamanoBytes: 10,
    });
    const history = view.history(1, 1);
    expect(history.map((a) => a.id)).toEqual([2, 1]);
    expect(history.some((a) => a.id === action.id)).toBe(false);
    expect(view.documents(1, 1).some((d) => d.id === doc.id)).toBe(false);
    expect(view.documents(1, 1).some((d) => !d['demandadoId'])).toBe(true);
    TestBed.inject(TestSession).select(3);
    expect(view.history(1, 1)).toEqual([]);
    expect(view.documents(1, 1)).toEqual([]);
  });
});
