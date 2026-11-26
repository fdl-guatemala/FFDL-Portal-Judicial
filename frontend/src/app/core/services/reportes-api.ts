import { HttpClient } from '@angular/common/http';
import { Service, inject } from '@angular/core';
import { API_BASE_URL, apiUrl } from '../http/api-config';

export type ValorReporte = string | number | boolean;
export type TipoColumna = 'TEXTO' | 'ENTERO' | 'DECIMAL' | 'FECHA' | 'FECHA_HORA' | 'BOOLEANO';

export interface ColumnaReporte {
  clave: string;
  etiqueta: string;
  tipo: TipoColumna;
  operadores: string[];
  ordenable: boolean;
}

export interface EntidadReporte {
  clave: string;
  etiqueta: string;
  columnas: ColumnaReporte[];
}

export interface CatalogoReportes {
  entidades: EntidadReporte[];
  tamanoPredeterminado: number;
  tamanoMaximo: number;
  filtrosMaximos: number;
  ordenamientosMaximos: number;
  limites: {
    filasPorHoja: number;
    filasPorLibro: number;
    celdas: number;
    bytesSalida: number;
    exportacionesSimultaneasPorUsuario: number;
  };
}

export interface OrdenReporte {
  campo: string;
  direccion: 'asc' | 'desc';
}

export interface HojaReporte {
  entidad: string;
  columnas: string[];
  filtros: { campo: string; operador: string; valor: ValorReporte }[];
  orden: OrdenReporte[];
}

export interface PaginaReporte {
  columnas: ColumnaReporte[];
  filas: (ValorReporte | null)[][];
  pagina: number;
  tamano: number;
  total: number;
  totalPaginas: number;
}

export const MIME_XLSX = 'application/vnd.openxmlformats-officedocument.spreadsheetml.sheet';

@Service()
export class ReportesApi {
  private readonly http = inject(HttpClient);
  private readonly base = inject(API_BASE_URL);

  catalogo() {
    return this.http.get<CatalogoReportes>(apiUrl(this.base, 'reportes/catalogo'), {
      cache: 'no-store',
    });
  }

  previsualizar(hoja: HojaReporte, pagina: number, tamano: number) {
    return this.http.post<PaginaReporte>(apiUrl(this.base, 'reportes/previsualizar'), {
      ...hoja,
      pagina,
      tamano,
    });
  }

  exportar(hojas: HojaReporte[]) {
    return this.http.post(
      apiUrl(this.base, 'reportes/exportar'),
      { hojas },
      {
        responseType: 'blob',
        headers: { Accept: MIME_XLSX },
      },
    );
  }
}
