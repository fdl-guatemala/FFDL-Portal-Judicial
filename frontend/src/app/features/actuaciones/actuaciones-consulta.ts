import { Service, inject } from '@angular/core';
import { forkJoin, map, of, switchMap, Observable, catchError, startWith } from 'rxjs';
import { ActuacionesApi } from '../../core/services/actuaciones-api';
import { FichaApi } from '../../core/services/ficha-api';
import { ActuacionLectura, ActuacionVista, CasoReferencia, DemandadoReferencia } from '../../core/models/actuaciones-api';
import { CasoDto, DemandadoDto } from '../../core/models/expediente-api';
import { Profile } from '../../core/models/prototype';
import { globalScope, readRecords } from '../../core/services/permissions';
import { ApiError } from '../../core/http/api-error';
import { validVersion } from '../../core/models/version';
import { validDate, validId } from './actuacion-form';

export type { ActuacionVista, CasoReferencia, DemandadoReferencia };
export interface Consulta<T> {
  scope: unknown;
  loading: boolean;
  data: T | null;
  error: string;
}
export class ConsultaError extends Error {}
export function pendiente<T>(scope: unknown): Consulta<T> {
  return { scope, loading: true, data: null, error: '' };
}
export function consultar<T>(request: Observable<T>, scope: unknown): Observable<Consulta<T>> {
  return request.pipe(
    map((data) => ({ scope, loading: false, data, error: '' })),
    catchError((error: unknown) =>
      of({
        scope,
        loading: false,
        data: null,
        error:
          error instanceof ApiError || error instanceof ConsultaError
            ? error.message
            : 'No se pudo completar la consulta.',
      }),
    ),
    startWith(pendiente<T>(scope)),
  );
}

function casoReferencia(caso: CasoDto): CasoReferencia {
  return {
    id: caso.id,
    sucursalId: caso.sucursalId,
    correlativo: caso.correlativo,
    noExpediente: caso.noExpediente,
  };
}
function demandadoReferencia(demandado: DemandadoDto): DemandadoReferencia {
  return { id: demandado.id, casoId: demandado.casoId, nombre: demandado.nombre };
}
function visible(caso: CasoReferencia, user: Profile): boolean {
  return readRecords(user) && (globalScope(user) || caso.sucursalId === user.sucursalId);
}
function relacion(
  a: ActuacionLectura,
  caso: CasoReferencia | undefined,
  demandado: DemandadoReferencia | null | undefined,
  user: Profile,
): ActuacionVista {
  if (
    !caso ||
    !validId(a.id) ||
    !validVersion(a.version) ||
    !validDate(a.fecha) ||
    typeof a.descripcion !== 'string' ||
    !a.descripcion.trim() ||
    caso.id !== a.casoId ||
    (a.demandadoId !== null &&
      (!demandado || demandado.id !== a.demandadoId || demandado.casoId !== caso.id))
  )
    throw new ConsultaError(
      'No se pudieron verificar las relaciones de la actuación. Vuelva a consultar.',
    );
  if (!visible(caso, user))
    throw new ConsultaError('Acceso denegado: el expediente está fuera de su alcance autorizado.');
  return { actuacion: a, caso, demandado: demandado ?? null };
}

@Service()
export class ActuacionesConsulta {
  private readonly api = inject(ActuacionesApi);
  private readonly ficha = inject(FichaApi);

  listado(user: Profile, params: Record<string, string | number>) {
    return this.api.pagina(params).pipe(
      map((data) => ({
        ...data,
        filas: data.filas.map(({ actuacion, caso, demandado }) => relacion(actuacion, caso, demandado, user)),
      })),
    );
  }
  detalle(id: number, user: Profile) {
    return this.api.obtener(id).pipe(
      switchMap((a) => {
        if (
          a.id !== id ||
          !validId(a.casoId) ||
          (a.demandadoId !== null && !validId(a.demandadoId))
        )
          throw new ConsultaError('La respuesta de la actuación no corresponde a la consulta.');
        return forkJoin({
          caso: this.ficha.caso(a.casoId),
          demandado: a.demandadoId === null ? of(null) : this.ficha.demandado(a.demandadoId),
        }).pipe(
          map((data) =>
            relacion(
              a,
              casoReferencia(data.caso),
              data.demandado === null ? null : demandadoReferencia(data.demandado),
              user,
            ),
          ),
        );
      }),
    );
  }
}
