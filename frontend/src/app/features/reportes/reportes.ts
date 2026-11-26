import { DecimalPipe } from '@angular/common';
import { Component, DestroyRef, computed, inject, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { Subscription, finalize } from 'rxjs';
import { DesplazamientoTabla } from '../../components/desplazamiento-tabla';
import { Loading } from '../../components/loading/loading';
import { Message } from '../../components/message/message';
import { PageHeader } from '../../components/page-header/page-header';
import { Pagination } from '../../components/pagination/pagination';
import {
  CatalogoReportes,
  EntidadReporte,
  HojaReporte,
  MIME_XLSX,
  OrdenReporte,
  ReportesApi,
} from '../../core/services/reportes-api';
import { Session } from '../../core/services/session';
import {
  FiltroHoja,
  Hoja,
  estadoHttp,
  mensajeReporte,
  mover,
  nombreExcel,
  prepararHoja,
  tipoEntrada,
  valorCelda,
  columnasVista,
} from './reportes-config';
import { ColumnasReporte } from './columnas-reporte';

@Component({
  imports: [
    ColumnasReporte,
    DecimalPipe,
    DesplazamientoTabla,
    Loading,
    Message,
    PageHeader,
    Pagination,
  ],
  templateUrl: './reportes.html',
  styleUrl: './reportes.scss',
})
export class Reportes {
  private readonly api = inject(ReportesApi);
  private readonly session = inject(Session);
  private readonly destroy = inject(DestroyRef);
  private readonly consultas = new Map<string, Subscription>();
  private catalogRequest?: Subscription;
  private exportRequest?: Subscription;
  private readonly urls = new Map<string, ReturnType<typeof setTimeout>>();
  private generacion = 0;
  private revisionExportacion = 0;
  private readonly nombreLocal = signal('');

  readonly catalogo = signal<CatalogoReportes | null>(null);
  readonly cargandoCatalogo = signal(false);
  readonly errorCatalogo = signal('');
  readonly hojas = signal<Hoja[]>([]);
  readonly activa = signal('');
  readonly nombre = this.nombreLocal.asReadonly();
  readonly exportando = signal(false);
  readonly estadoDescarga = signal('');
  readonly errorDescarga = signal('');
  readonly hoja = computed(() => this.hojas().find((h) => h.entidad.clave === this.activa()));
  readonly archivo = computed(() => nombreExcel(this.nombre()));
  readonly configuracion = computed(() => this.hojas().map(prepararHoja));
  readonly puedeExportar = computed(
    () =>
      this.configuracion().length > 0 &&
      this.configuracion().every((h) => h !== null) &&
      !this.exportando(),
  );
  readonly tamanos = computed(() => {
    const catalogo = this.catalogo();
    return catalogo
      ? [...new Set([10, 25, 50, catalogo.tamanoPredeterminado, catalogo.tamanoMaximo])]
          .filter((n) => n <= catalogo.tamanoMaximo)
          .sort((a, b) => a - b)
      : [];
  });
  readonly tipoEntrada = tipoEntrada;
  readonly columnasVista = columnasVista;
  readonly valorCelda = valorCelda;
  readonly operadores: Record<string, string> = {
    eq: 'Es igual a',
    contiene: 'Contiene',
    gte: 'Mayor o igual',
    lte: 'Menor o igual',
  };

  constructor() {
    this.session.contextChanges
      .pipe(takeUntilDestroyed(this.destroy))
      .subscribe(() => this.descartar());
    this.destroy.onDestroy(() => this.descartar());
    this.cargar();
  }

  cargar() {
    if (!this.session.canVisit('/reportes') || this.cargandoCatalogo()) return;
    this.cargandoCatalogo.set(true);
    this.errorCatalogo.set('');
    const generacion = this.generacion;
    this.catalogRequest = this.api
      .catalogo()
      .pipe(
        finalize(() => {
          if (generacion === this.generacion) this.cargandoCatalogo.set(false);
        }),
      )
      .subscribe({
        next: (catalogo) => {
          if (generacion === this.generacion) this.catalogo.set(catalogo);
        },
        error: (error) => {
          if (generacion === this.generacion)
            this.errorCatalogo.set(
              mensajeReporte(error, 'No se pudo cargar el catálogo de reportes.'),
            );
        },
      });
  }

  alternar(entidad: EntidadReporte, seleccionada: boolean) {
    if (Boolean(this.hojaPorEntidad(entidad.clave)) === seleccionada) return;
    this.invalidarMensajesExportacion();
    if (seleccionada) {
      this.hojas.update((hojas) => [
        ...hojas,
        {
          entidad,
          columnas: entidad.columnas.slice(0, 3).map((c) => c.clave),
          filtros: [],
          orden: [],
          tamano: this.catalogo()?.tamanoPredeterminado ?? 25,
          pagina: 0,
          vista: null,
          cargando: false,
          error: '',
        },
      ]);
      this.activa.set(entidad.clave);
      return;
    }
    this.cancelarConsulta(entidad.clave);
    const indice = this.hojas().findIndex((h) => h.entidad.clave === entidad.clave);
    this.hojas.update((hojas) => hojas.filter((h) => h.entidad.clave !== entidad.clave));
    if (this.activa() === entidad.clave)
      this.activa.set(this.hojas()[Math.min(indice, this.hojas().length - 1)]?.entidad.clave ?? '');
  }

  moverHoja(indice: number, delta: number) {
    const hojas = this.hojas();
    const orden = mover(hojas, indice, delta);
    if (orden === hojas) return;
    this.hojas.set(orden);
    this.invalidarMensajesExportacion();
  }

  cambiarColumnas(hoja: Hoja, columnas: string[]) {
    this.editar(hoja, { columnas });
  }

  editar(hoja: Hoja, cambio: Partial<Pick<Hoja, 'columnas' | 'filtros' | 'orden'>>) {
    const siguiente = { ...hoja, ...cambio };
    if (
      JSON.stringify([hoja.columnas, hoja.filtros, hoja.orden]) ===
      JSON.stringify([siguiente.columnas, siguiente.filtros, siguiente.orden])
    )
      return;
    if (JSON.stringify(prepararHoja(hoja)) !== JSON.stringify(prepararHoja(siguiente))) {
      this.invalidarMensajesExportacion();
    }
    const clave = hoja.entidad.clave;
    this.cancelarConsulta(clave);
    this.actualizar(clave, { ...cambio, vista: null, pagina: 0, cargando: false, error: '' });
  }

  agregarFiltro(hoja: Hoja) {
    const campo = hoja.entidad.columnas.find((c) => c.operadores.length);
    if (campo)
      this.editar(hoja, {
        filtros: [
          ...hoja.filtros,
          {
            campo: campo.clave,
            operador: campo.operadores[0],
            valor: '',
          },
        ],
      });
  }

  cambiarFiltro(hoja: Hoja, indice: number, cambio: Partial<FiltroHoja>) {
    const campo = hoja.entidad.columnas.find((c) => c.clave === cambio.campo);
    this.editar(hoja, {
      filtros: hoja.filtros.map((filtro, i) =>
        i !== indice
          ? filtro
          : campo
            ? { campo: campo.clave, operador: campo.operadores[0], valor: '' }
            : { ...filtro, ...cambio },
      ),
    });
  }

  agregarOrden(hoja: Hoja) {
    const campo = this.disponiblesOrden(hoja)[0];
    if (campo)
      this.editar(hoja, { orden: [...hoja.orden, { campo: campo.clave, direccion: 'asc' }] });
  }

  disponiblesOrden(hoja: Hoja, conservar = '') {
    return hoja.entidad.columnas.filter(
      (c) =>
        c.ordenable &&
        (c.clave === conservar || !hoja.orden.some((orden) => orden.campo === c.clave)),
    );
  }

  cambiarOrden(hoja: Hoja, indice: number, cambio: Partial<OrdenReporte>) {
    this.editar(hoja, {
      orden: hoja.orden.map((orden, i) => (i === indice ? { ...orden, ...cambio } : orden)),
    });
  }

  campo(hoja: Hoja, clave: string) {
    return hoja.entidad.columnas.find((c) => c.clave === clave);
  }

  hojaPorEntidad(clave: string) {
    return this.hojas().find((h) => h.entidad.clave === clave);
  }

  editable(hoja: Hoja) {
    return prepararHoja(hoja) !== null;
  }

  consultar(clave: string, pagina = 0, tamano?: number) {
    const hoja = this.hojas().find((item) => item.entidad.clave === clave);
    if (!hoja || !this.session.canVisit('/reportes')) return;
    const configuracion = prepararHoja(hoja);
    if (!configuracion) return;
    const cantidad = tamano ?? hoja.tamano;
    if (hoja.cargando && hoja.pagina === pagina && hoja.tamano === cantidad) return;
    this.cancelarConsulta(clave);
    this.actualizar(clave, { pagina, tamano: cantidad, cargando: true, error: '' });
    const generacion = this.generacion;
    const solicitud = this.api
      .previsualizar(configuracion, pagina, cantidad)
      .pipe(
        finalize(() => {
          if (generacion === this.generacion) this.actualizar(clave, { cargando: false });
        }),
      )
      .subscribe({
        next: (vista) => {
          if (generacion === this.generacion && this.session.canVisit('/reportes'))
            this.actualizar(clave, { vista, pagina: vista.pagina, tamano: vista.tamano });
        },
        error: (error) => {
          if (generacion === this.generacion)
            this.actualizar(clave, {
              vista: null,
              error: mensajeReporte(error, 'No se pudo obtener la vista previa.'),
            });
        },
      });
    if (!solicitud.closed) this.consultas.set(clave, solicitud);
  }

  exportar() {
    if (!this.puedeExportar() || !this.session.canVisit('/reportes')) return;
    const hojas = this.configuracion().filter((hoja): hoja is HojaReporte => hoja !== null);
    const nombre = this.archivo();
    const generacion = this.generacion;
    const revision = this.revisionExportacion;
    this.exportando.set(true);
    this.errorDescarga.set('');
    this.estadoDescarga.set('');
    this.exportRequest = this.api
      .exportar(hojas)
      .pipe(
        finalize(() => {
          if (generacion === this.generacion) this.exportando.set(false);
        }),
      )
      .subscribe({
        next: (blob) => {
          if (
            generacion !== this.generacion ||
            revision !== this.revisionExportacion ||
            !this.session.canVisit('/reportes')
          )
            return;
          if (blob.type !== MIME_XLSX || !blob.size) {
            this.errorDescarga.set('El servidor no devolvió un archivo Excel válido.');
            return;
          }
          this.descargar(blob, nombre);
        },
        error: (error) => {
          if (generacion !== this.generacion) return;
          if (revision === this.revisionExportacion)
            this.errorDescarga.set(mensajeReporte(error, 'No se pudo generar el archivo Excel.'));
          if (estadoHttp(error) === 409) this.session.refreshContext();
        },
      });
  }

  cambiarNombre(nombre: string) {
    const anterior = this.archivo();
    this.nombreLocal.set(nombre);
    if (anterior !== this.archivo()) this.invalidarMensajesExportacion();
  }

  private invalidarMensajesExportacion() {
    this.revisionExportacion++;
    this.errorDescarga.set('');
    this.estadoDescarga.set('');
  }

  private descargar(blob: Blob, nombre: string) {
    let url: string | undefined;
    const enlace = document.createElement('a');
    try {
      const destino = URL.createObjectURL(blob);
      url = destino;
      enlace.href = destino;
      enlace.download = nombre;
      enlace.hidden = true;
      document.body.append(enlace);
      enlace.click();
      this.urls.set(
        destino,
        setTimeout(() => this.liberar(destino), 1000),
      );
      this.estadoDescarga.set(
        'Archivo recibido. Se solicitó al navegador que iniciara la descarga.',
      );
    } catch {
      if (url) this.liberar(url);
      this.errorDescarga.set('El archivo se recibió, pero no se pudo iniciar la descarga.');
    } finally {
      enlace.remove();
    }
  }

  private liberar(url: string) {
    clearTimeout(this.urls.get(url));
    this.urls.delete(url);
    URL.revokeObjectURL(url);
  }

  private cancelarConsulta(clave: string) {
    this.consultas.get(clave)?.unsubscribe();
    this.consultas.delete(clave);
  }

  private actualizar(clave: string, cambio: Partial<Hoja>) {
    this.hojas.update((hojas) =>
      hojas.map((h) => (h.entidad.clave === clave ? { ...h, ...cambio } : h)),
    );
  }

  private descartar() {
    this.generacion++;
    this.catalogRequest?.unsubscribe();
    this.exportRequest?.unsubscribe();
    for (const consulta of this.consultas.values()) consulta.unsubscribe();
    this.consultas.clear();
    for (const url of this.urls.keys()) this.liberar(url);
    this.catalogo.set(null);
    this.hojas.set([]);
    this.activa.set('');
    this.nombreLocal.set('');
    this.errorCatalogo.set('');
    this.errorDescarga.set('');
    this.estadoDescarga.set('');
    this.cargandoCatalogo.set(false);
    this.exportando.set(false);
  }

  moverOrden(hoja: Hoja, indice: number, delta: number) {
    this.editar(hoja, { orden: mover(hoja.orden, indice, delta) });
  }

  quitarFiltro(hoja: Hoja, indice: number) {
    this.editar(hoja, { filtros: hoja.filtros.filter((_, i) => i !== indice) });
  }

  quitarOrden(hoja: Hoja, indice: number) {
    this.editar(hoja, { orden: hoja.orden.filter((_, i) => i !== indice) });
  }
}
