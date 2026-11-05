export interface ActuacionLectura {
  readonly id: number;
  readonly casoId: number;
  readonly demandadoId: number | null;
  readonly fecha: string;
  readonly descripcion: string;
  readonly usuarioId: number | null;
  readonly version: number;
}

export interface ActuacionCreacion {
  casoId: number;
  demandadoId: number | null;
  fecha: string;
  descripcion: string;
}

export interface ActuacionActualizacion extends ActuacionCreacion {
  version: number;
}
