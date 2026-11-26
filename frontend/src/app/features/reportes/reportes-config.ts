import { HttpErrorResponse } from '@angular/common/http';
import { ApiError } from '../../core/http/api-error';
import {
  ColumnaReporte,
  EntidadReporte,
  HojaReporte,
  OrdenReporte,
  PaginaReporte,
  TipoColumna,
  ValorReporte,
} from '../../core/services/reportes-api';

export interface FiltroHoja {
  campo: string;
  operador: string;
  valor: string;
}

export interface Hoja {
  entidad: EntidadReporte;
  columnas: string[];
  filtros: FiltroHoja[];
  orden: OrdenReporte[];
  tamano: number;
  pagina: number;
  vista: PaginaReporte | null;
  cargando: boolean;
  error: string;
}

export function mover<T>(lista: T[], indice: number, delta: number): T[] {
  const destino = indice + delta;
  if (indice < 0 || indice >= lista.length || destino < 0 || destino >= lista.length) return lista;
  const copia = [...lista];
  [copia[indice], copia[destino]] = [copia[destino], copia[indice]];
  return copia;
}

export function columnasVista(columnas: ColumnaReporte[]) {
  const indices = columnas.map((_, indice) => indice);
  const correlativo = columnas.findIndex((columna) => columna.clave === 'correlativo');
  return correlativo > 0
    ? [correlativo, ...indices.filter((indice) => indice !== correlativo)]
    : indices;
}

export function valorCelda(valor: ValorReporte | null, tipo: TipoColumna) {
  if (valor === null) return '—';
  if (typeof valor === 'boolean') return valor ? 'Sí' : 'No';
  if (typeof valor !== 'string' || (tipo !== 'FECHA' && tipo !== 'FECHA_HORA')) return valor;

  // El API entrega LocalDate y LocalDateTime sin desplazamiento de zona.
  const partes = /^(\d{4})-(\d{2})-(\d{2})(?:T(\d{2}:\d{2})(?::\d{2}(?:\.\d+)?)?)?$/.exec(valor);
  if (!partes || (tipo === 'FECHA_HORA' && !partes[4])) return valor;
  const fecha = [partes[3], partes[2], partes[1]].join('/');
  return tipo === 'FECHA' ? fecha : fecha + ' ' + partes[4];
}

export function tipoEntrada(columna?: ColumnaReporte) {
  switch (columna?.tipo) {
    case 'ENTERO':
    case 'DECIMAL':
      return 'number';
    case 'FECHA':
      return 'date';
    case 'FECHA_HORA':
      return 'datetime-local';
    default:
      return 'text';
  }
}

export function prepararHoja(hoja: Hoja): HojaReporte | null {
  if (!hoja.columnas.length) return null;
  const filtros: HojaReporte['filtros'] = [];
  for (const filtro of hoja.filtros) {
    const columna = hoja.entidad.columnas.find((c) => c.clave === filtro.campo);
    const texto = filtro.valor.trim();
    if (!columna?.operadores.includes(filtro.operador) || !texto) return null;
    let valor: string | number | boolean = texto;
    if (columna.tipo === 'BOOLEANO') {
      if (texto !== 'true' && texto !== 'false') return null;
      valor = texto === 'true';
    }
    if (columna.tipo === 'ENTERO' || columna.tipo === 'DECIMAL') {
      valor = Number(texto);
      if (!Number.isFinite(valor)) return null;
      if (
        columna.tipo === 'ENTERO' &&
        (!Number.isInteger(valor) || valor < -2147483648 || valor > 2147483647)
      )
        return null;
    }
    filtros.push({ campo: filtro.campo, operador: filtro.operador, valor });
  }
  return { entidad: hoja.entidad.clave, columnas: hoja.columnas, filtros, orden: hoja.orden };
}

export function nombreExcel(nombre: string) {
  const limpio = nombre
    .normalize('NFC')
    .trim()
    .replace(/(?:\.xlsx)+$/i, '')
    .replace(/[^\p{L}\p{N} _-]+/gu, '-')
    .replace(/^[-\s]+|[-\s]+$/g, '');
  const base = [...limpio].slice(0, 60).join('').trim();
  const reservado = /^(con|prn|aux|nul|com[1-9]|lpt[1-9])$/i.test(base.normalize('NFKC'));
  return `${!base || reservado ? 'reportes-webjudicial' : base}.xlsx`;
}

export function estadoHttp(error: unknown) {
  return error instanceof ApiError || error instanceof HttpErrorResponse ? error.status : 0;
}

export function mensajeReporte(error: unknown, defecto: string) {
  switch (estadoHttp(error)) {
    case 401:
      return 'La sesión venció. Inicie sesión nuevamente.';
    case 403:
      return 'No tiene permiso para acceder a esta operación de Reportes.';
    case 409:
      return 'El contexto cambió. Vuelva a abrir Reportes cuando termine la actualización.';
    case 422:
      return 'El reporte supera un límite de generación. Reduzca las filas, columnas o el texto mediante filtros.';
    case 429:
      return 'Hay una exportación en curso. Espere unos momentos y vuelva a intentarlo.';
    case 503:
      return 'El servicio de reportes no está disponible temporalmente. Intente más tarde.';
    default:
      return defecto;
  }
}
