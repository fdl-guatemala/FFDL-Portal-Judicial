import { HttpClient } from '@angular/common/http';
import { Service, inject } from '@angular/core';
import { Observable, defer, map, switchMap, takeUntil, throwError } from 'rxjs';
import { API_BASE_URL, apiUrl } from '../http/api-config';
import { ApiError } from '../http/api-error';
import {
  LotePreparacion,
  PaginaPreparacion,
  esUuid,
  rutaLotes,
} from '../models/legacy-preparacion';
import { AuthApi } from './auth-api';
import { LEGACY_PREPARATION_ENABLED } from './legacy-preview-pilot';
import { Session } from './session';

export type PreparacionOperacion = 'guardar' | 'listar' | 'consultar';

export function mensajePreparacion(error: unknown, operacion: PreparacionOperacion): string {
  switch (error instanceof ApiError ? error.status : -1) {
    case 0:
      return operacion === 'guardar'
        ? 'No se recibió la confirmación. Puede reintentar con la misma vista previa.'
        : 'No se pudo conectar. Intente de nuevo.';
    case 401:
      return 'La sesión ya no es válida. Inicie sesión nuevamente.';
    case 403:
      return 'La solicitud fue denegada. Verifique su sesión y permisos.';
    case 404:
      if (operacion === 'listar') return 'La consulta de lotes no está disponible en este entorno.';
      if (operacion === 'guardar') return 'La vista previa o el guardado ya no están disponibles.';
      return 'El lote no está disponible.';
    case 409:
      return 'La solicitud tiene un conflicto. Revise el contexto y la vigencia antes de continuar.';
    case 422:
      return 'El archivo no cumple la estructura requerida para guardar.';
    case 503:
      return 'La preparación financiera no está disponible temporalmente.';
    default:
      return operacion === 'guardar'
        ? 'No se pudo confirmar el guardado. Puede reintentar con la misma vista previa.'
        : 'No se pudo completar la consulta.';
  }
}

@Service()
export class LegacyPreparacionApi {
  private readonly http = inject(HttpClient);
  private readonly auth = inject(AuthApi);
  private readonly session = inject(Session);
  private readonly enabled = inject(LEGACY_PREPARATION_ENABLED);
  private readonly endpoint = apiUrl(inject(API_BASE_URL), 'legacy/preparaciones');

  guardar(vistaId: string) {
    return this.autorizadaCartera(() => {
      if (!esUuid(vistaId)) return throwError(() => new Error('Vista previa inválida'));
      return this.auth.csrf().pipe(
        switchMap(() =>
          this.http.post<{ loteId?: unknown; nuevo?: unknown; analisisId?: number }>(
            this.endpoint,
            { vistaId },
            { observe: 'response', cache: 'no-store' },
          ),
        ),
        map(({ status, body }) => {
          if (
            !esUuid(body?.loteId) ||
            (status !== 201 && status !== 200) ||
            body.nuevo !== (status === 201)
          ) {
            throw new Error('Respuesta de guardado inválida');
          }
          return {
            id: body.loteId,
            creado: status === 201,
            ...(Number.isSafeInteger(body.analisisId) ? { analisisId: body.analisisId } : {}),
          };
        }),
      );
    });
  }

  publicacion(sucursal: number) {
    return this.autorizadaCartera(() =>
      this.http.get<{ sucursalId: number; version: number; loteId: string | null }>(
        `${this.endpoint}/cartera/publicaciones/${sucursal}`,
        { cache: 'no-store' },
      ),
    );
  }

  publicar(comando: {
    sucursalId: number;
    solicitudId: string;
    loteId: string;
    analisisId: number;
    versionEsperada: number;
  }) {
    return this.autorizadaCartera(() =>
      this.auth
        .csrf()
        .pipe(
          switchMap(() =>
            this.http.post<{ version: number; solicitudId: string }>(
              `${this.endpoint}/cartera/publicaciones`,
              comando,
              { cache: 'no-store' },
            ),
          ),
        ),
    );
  }

  private autorizadaCartera<T>(solicitud: () => Observable<T>): Observable<T> {
    return defer(() => {
      if (!this.enabled || !this.session.canVisit('/legacy-financiero'))
        return throwError(() => new Error('Preparación no disponible'));
      return solicitud().pipe(takeUntil(this.session.contextChanges));
    });
  }

  listar(page: number, size: number) {
    return this.autorizada(() =>
      this.http
        .get<PaginaPreparacion>(this.endpoint, {
          params: { page, size },
          cache: 'no-store',
        })
        .pipe(
          map(({ lotes, page, size, total }) => ({
            lotes: lotes.map(loteVisible),
            page,
            size,
            total,
          })),
        ),
    );
  }

  consultar(id: string) {
    return this.autorizada(() =>
      this.http
        .get<LotePreparacion>(`${this.endpoint}/${encodeURIComponent(id)}`, { cache: 'no-store' })
        .pipe(map(loteVisible)),
    );
  }

  private autorizada<T>(solicitud: () => Observable<T>): Observable<T> {
    return defer(() => {
      if (!this.enabled || !this.session.canVisit(rutaLotes))
        return throwError(() => new Error('Preparación no disponible'));
      return solicitud().pipe(takeUntil(this.session.contextChanges));
    });
  }
}

function loteVisible({
  id,
  fuente,
  creadoEn,
  retenerHasta,
  estado,
  analisis,
}: LotePreparacion): LotePreparacion {
  const lote: LotePreparacion = { id, fuente, creadoEn, retenerHasta, estado };
  if (estado === 'VIGENTE' && retenerHasta && analisis) {
    const { numero, versionLector, versionReglas, conteos } = analisis;
    lote.analisis = {
      numero,
      versionLector,
      versionReglas,
      conteos: {
        totalFilas: conteos.totalFilas,
        filasVElegibles: conteos.filasVElegibles,
        filasVInvalidas: conteos.filasVInvalidas,
        filasFExcluidas: conteos.filasFExcluidas,
        filasFInvalidas: conteos.filasFInvalidas,
        filasIndicadorInvalido: conteos.filasIndicadorInvalido,
      },
    };
  }
  return lote;
}
