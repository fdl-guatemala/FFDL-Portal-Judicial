export interface Pagina<T> {
  filas: T[];
  total: number;
  pagina: number;
  hayRegistros: boolean;
}

export interface Referencias<T> {
  resultados: Pagina<T>;
  seleccionada: T | null;
}
