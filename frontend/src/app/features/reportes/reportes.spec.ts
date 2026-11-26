import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { CatalogoReportes, MIME_XLSX } from '../../core/services/reportes-api';
import { Session } from '../../core/services/session';
import { Subject } from 'rxjs';
import { columnasVista, mensajeReporte, nombreExcel, valorCelda } from './reportes-config';
import { Reportes } from './reportes';
import { HttpErrorResponse } from '@angular/common/http';

const catalogo: CatalogoReportes = {
  entidades: ['expedientes', 'demandados'].map((clave) => ({
    clave,
    etiqueta: clave,
    columnas: [
      {
        clave: 'sucursal',
        etiqueta: 'Sucursal',
        tipo: 'TEXTO',
        operadores: ['eq'],
        ordenable: true,
      },
      {
        clave: 'correlativo',
        etiqueta: 'Correlativo',
        tipo: 'ENTERO',
        operadores: ['eq', 'gte'],
        ordenable: true,
      },
    ],
  })),
  tamanoPredeterminado: 25,
  tamanoMaximo: 100,
  filtrosMaximos: 20,
  ordenamientosMaximos: 5,
  limites: {
    filasPorHoja: 25000,
    filasPorLibro: 50000,
    celdas: 500000,
    bytesSalida: 20971520,
    exportacionesSimultaneasPorUsuario: 1,
  },
};

describe('Reportes', () => {
  const contexto = new Subject<void>();
  let http: HttpTestingController;
  let pantalla: Reportes;

  beforeEach(() => {
    TestBed.configureTestingModule({
      providers: [
        provideHttpClient(),
        provideHttpClientTesting(),
        { provide: Session, useValue: { contextChanges: contexto, canVisit: () => true } },
      ],
    });
    http = TestBed.inject(HttpTestingController);
    pantalla = TestBed.createComponent(Reportes).componentInstance;
    http.expectOne('/api/reportes/catalogo').flush(catalogo);
  });

  afterEach(() => {
    http.verify();
    vi.unstubAllGlobals();
    vi.restoreAllMocks();
  });

  it('preserva hojas independientes, tipos y orden al consultar otra página', () => {
    pantalla.alternar(catalogo.entidades[0], true);
    pantalla.alternar(catalogo.entidades[1], true);
    pantalla.agregarFiltro(pantalla.hoja()!);
    pantalla.cambiarFiltro(pantalla.hoja()!, 0, { campo: 'correlativo' });
    pantalla.cambiarFiltro(pantalla.hoja()!, 0, { operador: 'gte', valor: '2' });
    pantalla.cambiarColumnas(pantalla.hoja()!, ['correlativo', 'sucursal']);
    pantalla.agregarOrden(pantalla.hoja()!);
    pantalla.cambiarOrden(pantalla.hoja()!, 0, { direccion: 'desc' });
    pantalla.activa.set('expedientes');
    expect(pantalla.hoja()?.filtros).toEqual([]);
    pantalla.activa.set('demandados');
    pantalla.consultar('demandados', 1, 50);
    const req = http.expectOne('/api/reportes/previsualizar');
    expect(req.request.body).toEqual({
      entidad: 'demandados',
      columnas: ['correlativo', 'sucursal'],
      pagina: 1,
      tamano: 50,
      filtros: [{ campo: 'correlativo', operador: 'gte', valor: 2 }],
      orden: [{ campo: 'sucursal', direccion: 'desc' }],
    });
    req.flush({ columnas: [], filas: [[2]], pagina: 1, tamano: 50, total: 51, totalPaginas: 2 });
    expect(pantalla.hoja()?.vista?.filas).toEqual([[2]]);
  });

  it('cancela consultas al editar su hoja y descarta toda la configuración al cambiar contexto', () => {
    pantalla.alternar(catalogo.entidades[0], true);
    pantalla.consultar('expedientes');
    const vista = http.expectOne('/api/reportes/previsualizar');
    pantalla.cambiarColumnas(pantalla.hoja()!, ['correlativo', 'sucursal']);
    expect(vista.cancelled).toBe(true);
    expect(pantalla.hoja()?.vista).toBeNull();
    pantalla.exportar();
    const exportacion = http.expectOne('/api/reportes/exportar');
    contexto.next();
    expect(exportacion.cancelled).toBe(true);
    expect(pantalla.hojas()).toEqual([]);
    expect(pantalla.catalogo()).toBeNull();
  });

  it('envía una sola exportación, usa nombre seguro y revoca la URL al salir', () => {
    const crear = vi.fn(() => 'blob:prueba');
    const revocar = vi.fn();
    vi.stubGlobal(
      'URL',
      class extends URL {
        static override createObjectURL = crear;
        static override revokeObjectURL = revocar;
      },
    );
    const enlace = vi.spyOn(HTMLAnchorElement.prototype, 'click').mockImplementation(function (
      this: HTMLAnchorElement,
    ) {
      expect(this.download).toBe('Cierre noviembre.xlsx');
    });
    pantalla.alternar(catalogo.entidades[0], true);
    pantalla.alternar(catalogo.entidades[1], true);
    pantalla.moverHoja(1, -1);
    pantalla.cambiarNombre('Cierre noviembre.xlsx');
    pantalla.exportar();
    pantalla.exportar();
    const req = http.expectOne('/api/reportes/exportar');
    expect(req.request.responseType).toBe('blob');
    expect(req.request.body.hojas.map((h: { entidad: string }) => h.entidad)).toEqual([
      'demandados',
      'expedientes',
    ]);
    req.flush(new Blob(['excel'], { type: MIME_XLSX }));
    expect(enlace).toHaveBeenCalledTimes(1);
    expect(pantalla.estadoDescarga()).toContain('Archivo recibido');
    pantalla.cambiarNombre(' Cierre noviembre ');
    expect(pantalla.estadoDescarga()).toContain('Archivo recibido');
    pantalla.activa.set('expedientes');
    expect(pantalla.estadoDescarga()).toContain('Archivo recibido');
    pantalla.moverHoja(1, -1);
    expect(pantalla.estadoDescarga()).toBe('');
    contexto.next();
    expect(revocar).toHaveBeenCalledWith('blob:prueba');
  });

  it('descarta el archivo tardío incluso al volver al orden anterior', () => {
    const enlace = vi.spyOn(HTMLAnchorElement.prototype, 'click');
    pantalla.alternar(catalogo.entidades[0], true);
    pantalla.exportar();
    const exportacion = http.expectOne('/api/reportes/exportar');
    pantalla.cambiarColumnas(pantalla.hoja()!, ['sucursal']);
    pantalla.cambiarColumnas(pantalla.hoja()!, ['sucursal', 'correlativo']);
    pantalla.exportar();
    http.expectNone('/api/reportes/exportar');
    exportacion.flush(new Blob(['excel'], { type: MIME_XLSX }));
    expect(enlace).not.toHaveBeenCalled();
    expect(pantalla.estadoDescarga()).toBe('');
    expect(pantalla.puedeExportar()).toBe(true);
  });

  it('ignora errores tardíos y limpia los errores visibles al cambiar el reporte', () => {
    pantalla.alternar(catalogo.entidades[0], true);
    pantalla.exportar();
    const tardia = http.expectOne('/api/reportes/exportar');
    pantalla.agregarFiltro(pantalla.hoja()!);
    tardia.flush(null, { status: 503, statusText: 'Unavailable' });
    expect(pantalla.errorDescarga()).toBe('');
    pantalla.quitarFiltro(pantalla.hoja()!, 0);
    pantalla.exportar();
    http
      .expectOne('/api/reportes/exportar')
      .flush(null, { status: 503, statusText: 'Unavailable' });
    expect(pantalla.errorDescarga()).toContain('temporalmente');
    pantalla.alternar(catalogo.entidades[1], true);
    expect(pantalla.errorDescarga()).toBe('');
  });

  it('proyecta el correlativo solo en la vista y conserva las fechas locales', () => {
    const columnas = catalogo.entidades[0].columnas;
    expect(columnasVista(columnas)).toEqual([1, 0]);
    expect(columnasVista(columnas.slice(0, 1))).toEqual([0]);
    expect(columnas.map((columna) => columna.clave)).toEqual(['sucursal', 'correlativo']);
    expect(valorCelda('2026-11-01', 'FECHA')).toBe('01/11/2026');
    expect(valorCelda('2026-11-01T00:05:18.123456', 'FECHA_HORA')).toBe('01/11/2026 00:05');
    expect(valorCelda(null, 'FECHA')).toBe('—');
    expect(valorCelda('2026-11-01', 'TEXTO')).toBe('2026-11-01');
  });

  it.each([401, 403, 422, 429, 503])('explica el error HTTP %i', (status) => {
    const mensaje = mensajeReporte(new HttpErrorResponse({ status }), 'Estado desconocido');
    expect(mensaje).not.toBe('Estado desconocido');
  });

  it('limpia segmentos, caracteres de control y nombres reservados', () => {
    expect(nombreExcel('../Nómina\\2026.xlsx')).toBe('Nómina-2026.xlsx');
    expect(nombreExcel('CON.xlsx')).toBe('reportes-webjudicial.xlsx');
    expect(nombreExcel('COM¹.xlsx')).toBe('reportes-webjudicial.xlsx');
    expect(nombreExcel('')).toBe('reportes-webjudicial.xlsx');
  });
});
