import { TestBed } from '@angular/core/testing';
import { MockStore } from './mock-store';
import { Session } from './session';
import { TestSession } from './session.testing';
describe('Prototipo en memoria', () => {
  let store: MockStore;
  let session: TestSession;
  beforeEach(() => {
    TestBed.configureTestingModule({ providers: [{ provide: Session, useExisting: TestSession }] });
    store = TestBed.inject(MockStore);
    session = TestBed.inject(TestSession);
  });
  it('limita expedientes y registros relacionados a la sucursal del perfil', () => {
    session.select(3);
    expect(store.list('casos').map((c) => c.id)).toEqual([2]);
    expect(store.find('casos', 1)).toBeUndefined();
    expect(store.list('demandados').map((d) => d.id)).toEqual([2]);
    expect(store.list('actuaciones')).toEqual([]);
  });
  it('impide escrituras de perfiles de lectura y edición fuera de sucursal', () => {
    session.select(4);
    expect(() => store.save('casos', { correlativo: 4 })).toThrow();
    session.select(3);
    expect(() => store.save('casos', { correlativo: 4 }, 1)).toThrow();
  });
  it('descarta contraseñas tanto en usuarios como en auditoría', () => {
    const row = store.save('usuarios', {
      nombre: 'Demo',
      correo: 'demo@example.test',
      contrasena: 'valor-descartado',
      rolId: 1,
    });
    expect(row['contrasena']).toBeUndefined();
    expect(store.audit()[0].valorNuevo?.['contrasena']).toBeUndefined();
  });
  it('rechaza demandados de otro expediente al registrar actuaciones', () => {
    expect(() =>
      store.save('actuaciones', {
        casoId: 1,
        demandadoId: 2,
        fecha: '2026-10-01',
        descripcion: 'Demo',
      }),
    ).toThrow();
  });
  it('actualiza datos y agrega una modificación simulada al historial', () => {
    store.save('casos', { juzgado: 'Otro ejemplo' }, 1);
    expect(store.find('casos', 1)?.['juzgado']).toBe('Otro ejemplo');
    expect(store.audit()[0].valorAnterior?.['juzgado']).toBe('Juzgado de ejemplo');
    expect(store.audit()[0].accion).toBe('EDITAR');
  });
});
