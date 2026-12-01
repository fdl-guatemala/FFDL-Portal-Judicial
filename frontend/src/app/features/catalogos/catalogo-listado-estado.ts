import { Service, DestroyRef, computed, inject, signal } from '@angular/core';
import { toObservable, toSignal } from '@angular/core/rxjs-interop';
import { HttpClient } from '@angular/common/http';
import { Router } from '@angular/router';
import { Subject, catchError, combineLatest, map, of, startWith, switchMap } from 'rxjs';
import { API_BASE_URL, apiUrl } from '../../core/http/api-config';
import { ApiError } from '../../core/http/api-error';
import { Session } from '../../core/services/session';

interface NombreCatalogo {
  id: number;
  nombre: string;
}

interface LecturaCatalogo {
  loading: boolean;
  data: NombreCatalogo[] | null;
  error: string;
}

const cargando: LecturaCatalogo = { loading: true, data: null, error: '' };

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

  listado(clave: string, endpoint: string, mensajes: { denegado: string; error: string }) {
    const session = inject(Session);
    const http = inject(HttpClient);
    const url = apiUrl(inject(API_BASE_URL), endpoint);
    const notice = signal<string>(inject(Router).currentNavigation()?.extras.state?.['catalogSuccess'] ?? '');
    const claveUsuario = clave + ':' + session.profile().id;
    const inicial = this.obtener(claveUsuario);
    const query = signal(inicial.query);
    const page = signal(inicial.page);
    const size = signal(inicial.size);
    const retry = new Subject<void>();
    inject(DestroyRef).onDestroy(() =>
      this.guardar(claveUsuario, { query: query(), page: page(), size: size() }),
    );

    // Reconstruir la consulta al cambiar de identidad o revisión descarta respuestas anteriores.
    const scope = computed(() => ({
      allowed: session.reader(),
      user: session.profile(),
      revision: session.preview()?.revision,
    }));
    const filtrar = (data: NombreCatalogo[]) => {
      const texto = query().trim().toLocaleLowerCase('es-GT');
      return data.filter((item) => item.nombre.toLocaleLowerCase('es-GT').includes(texto));
    };
    const state = toSignal(
      combineLatest([toObservable(scope), retry.pipe(startWith(undefined))]).pipe(
        switchMap(([contexto]) => {
          if (!contexto.allowed)
            return of<LecturaCatalogo>({ loading: false, data: null, error: mensajes.denegado });
          return http.get<NombreCatalogo[]>(url).pipe(
            map((data) => {
              const total = filtrar(data).length;
              page.update((actual) => Math.min(actual, Math.max(1, Math.ceil(total / size()))));
              return { loading: false, data, error: '' };
            }),
            catchError((error: unknown) => of<LecturaCatalogo>({
              loading: false,
              data: null,
              error: error instanceof ApiError ? error.message : mensajes.error,
            })),
            startWith(cargando),
          );
        }),
      ),
      { initialValue: cargando },
    );
    const filtered = computed(() => filtrar(state().data ?? []));
    const rows = computed(() => filtered().slice((page() - 1) * size(), page() * size()));
    const deleted = () => {
      notice.set('Registro eliminado correctamente.');
      if (rows().length === 1 && page() > 1) page.update((value) => value - 1);
      retry.next();
    };
    const search = (event: Event) => {
      query.set((event.target as HTMLInputElement).value);
      page.set(1);
    };
    return { notice, retry, query, page, size, state, filtered, rows, deleted, search };
  }
}
