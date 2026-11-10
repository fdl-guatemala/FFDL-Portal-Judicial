import { Service } from '@angular/core';

/** Conserva búsqueda y página al volver del editor, sin almacenar datos de expedientes. */
@Service()
export class CatalogoListadoEstado {
  private readonly estados = new Map<string, { query: string; page: number; size: number }>();
  obtener(clave: string) {
    return this.estados.get(clave) ?? { query: '', page: 1, size: 10 };
  }
  guardar(clave: string, estado: { query: string; page: number; size: number }) {
    this.estados.set(clave, estado);
  }
}
