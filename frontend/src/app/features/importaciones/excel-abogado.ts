import { HttpErrorResponse } from '@angular/common/http';
import { Component, DestroyRef, ElementRef, computed, effect, inject, signal, viewChild } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { Router, RouterLink } from '@angular/router';
import { DatePipe, DecimalPipe } from '@angular/common';
import { Subscription, finalize } from 'rxjs';
import { PageHeader } from '../../components/page-header/page-header';
import { Message } from '../../components/message/message';
import { Pagination } from '../../components/pagination/pagination';
import { RegistroCorrespondencias } from './registro-correspondencias';
import { RevisionActuacionesPendientes } from './revision-actuaciones-pendientes';
import { ApiError } from '../../core/http/api-error';
import { Session } from '../../core/services/session';
import {
  AnalisisHistoricoApi, AparicionCatalogo, CandidatoCatalogo, DetalleGrupoCatalogo, FiltrosAnalisis,
  PaginaAnalisis, PosicionHistorica, ResumenAnalisis, SeccionAnalisis,
} from './analisis-historico-api';

const MAX_BYTES = 20 * 1024 * 1024;
const RUTA = '/importaciones/excel-abogado';
interface SimulacionCatalogo {
  destino: CandidatoCatalogo;
  celdas: AparicionCatalogo[];
}
const CONTEOS: ReadonlyArray<readonly [keyof ResumenAnalisis, string]> = [
  ['sheets', 'Hojas analizadas'], ['cases', 'Expedientes identificados'], ['parties', 'Demandados identificados'],
  ['casesWithUnresolvedParties', 'Expedientes con demandados por revisar'],
  ['actions', 'Actuaciones identificadas'], ['linkedActions', 'Actuaciones vinculadas'],
  ['pendingActions', 'Actuaciones pendientes'], ['omittedActions', 'Actuaciones omitidas'],
  ['issues', 'Incidencias'], ['unresolvedCatalogs', 'Referencias de catálogo pendientes de resolver'],
  ['catalogConflicts', 'Conflictos de catálogos'], ['possibleDuplicates', 'Posibles duplicados'],
  ['casesRequiringReview', 'Expedientes pendientes de revisión'],
];

@Component({
  imports: [PageHeader, Message, RouterLink, DecimalPipe, DatePipe, Pagination, RegistroCorrespondencias, RevisionActuacionesPendientes],
  host: { '(document:visibilitychange)': 'verificarVigencia()', '(window:focus)': 'verificarVigencia()' },
  styleUrl: './importaciones.scss',
  templateUrl: './excel-abogado.html',
})
export class ExcelAbogado {
  readonly session = inject(Session);
  private readonly router = inject(Router);
  private readonly api = inject(AnalisisHistoricoApi);
  readonly archivo = signal<{ nombre: string; bytes: number; tipo: string } | null>(null);
  readonly error = signal('');
  readonly validando = signal(false);
  readonly analizando = signal(false);
  readonly consultando = signal(false);
  readonly actualizando = signal(false);
  readonly resumen = signal<ResumenAnalisis | null>(null);
  readonly resultado = signal<PaginaAnalisis | null>(null);
  readonly seccion = signal<SeccionAnalisis>('expedientes');
  readonly paginas = [10, 25, 50, 100];
  readonly secciones = [
    ['expedientes', 'Expedientes'], ['actuaciones', 'Actuaciones'], ['incidencias', 'Incidencias'],
    ['referencias-catalogo', 'Referencias de catálogo'], ['correspondencias-agrupadas', 'Correspondencias agrupadas'],
  ] as const;
  readonly expedienteEnRevision = signal<number | null>(null);
  readonly filtro = signal('');
  private paginaExpedientes = 1;
  private filtroExpedientes = '';
  readonly filtros = {
    expedientes: [['REVIEW', 'Requieren revisión']],
    actuaciones: [['ASSOCIATED', 'Vinculadas'], ['PENDING', 'Pendientes'], ['OMITTED', 'Omitidas']],
    incidencias: [['WARNING', 'Advertencias'], ['ERROR', 'Errores']],
    'referencias-catalogo': [['LITERAL', 'Coincidencia literal'], ['MULTIPLE', 'Múltiples candidatos'],
      ['NO_MATCH', 'Sin coincidencia'], ['PROPOSAL', 'Propuesta'], ['NOT_CHECKED', 'Sin cotejar']],
    'correspondencias-agrupadas': [],
  } as const;
  readonly grupo = signal<DetalleGrupoCatalogo | null>(null);
  readonly consultandoGrupo = signal(false);
  readonly destino = signal<number | null>(null);
  readonly simulacion = signal<SimulacionCatalogo | null>(null);
  readonly propuestaRegistro = computed(() => {
    const propuesta = this.simulacion();
    return propuesta ? { destinationId: propuesta.destino.id, cellIds: propuesta.celdas.map(celda => celda.cellId) } : null;
  });
  readonly simulada = signal(false);
  readonly pagina = signal(1);
  readonly tamano = signal(25);
  readonly conteos = computed(() => {
    const data = this.resumen();
    return data ? CONTEOS.flatMap(([key, etiqueta]) => {
      const cantidad = data[key];
      return typeof cantidad === 'number' ? [{ etiqueta, cantidad }] : [];
    }) : [];
  });
  readonly estados: Record<string, string> = {
    VALID: 'Válido para revisión', WARNINGS: 'Con advertencias', REVIEW_REQUIRED: 'Revisión requerida',
    UNINTERPRETABLE: 'Sin interpretar', CONFIRMED: 'Confirmada', PENDING: 'Pendiente', UNKNOWN: 'Desconocida',
    CONFLICT: 'En conflicto', UNAPPROVED_PROPOSAL: 'Propuesta sin aprobar',
    ASSOCIATED: 'Vinculada', OMITTED: 'Omitida', REVIEW: 'Revisión requerida',
    WARNING: 'Advertencia', ERROR: 'Error',
  };
  readonly categorias: Record<string, string> = {
    STRUCTURE: 'Estructura', CASE: 'Expediente', IDENTITY: 'Identificación y asociación', PARTY: 'Demandados',
    ACTION: 'Actuación', CATALOG: 'Catálogo',
  };
  readonly comparaciones: Record<string, string> = {
    NOT_CHECKED: 'Sin cotejar', LITERAL: 'Coincidencia literal', MULTIPLE: 'Múltiples candidatos',
    NO_MATCH: 'Sin coincidencia', PROPOSAL: 'Propuesta sin aprobar',
  };
  readonly catalogos: Record<string, string> = {
    juzgados: 'Juzgado', oficiales: 'Oficial', tipos_juicio: 'Tipo de juicio',
    tipos_garantia: 'Tipo de garantía', estados: 'Estado',
  };
  readonly mensajes: Record<string, string> = {
    DUPLICATE_CASE: 'Posible expediente duplicado',
    CURRENT_DATABASE_VERIFICATION_REQUIRED: 'Requiere verificación contra el catálogo vigente',
    UNKNOWN_CATALOG_REFERENCE: 'Referencia de catálogo desconocida',
    SOURCE_FORMULA_REQUIRES_VERIFICATION: 'Fórmula pendiente de verificar',
    ASSOCIATION_REQUIRES_REVIEW: 'Asociación pendiente de revisión',
    DATE_REQUIRES_REVIEW: 'Fecha pendiente de revisión',
    HISTORICAL_AUTHOR_UNKNOWN: 'Autor histórico sin verificar',
    POSSIBLE_DUPLICATE_CONTENT_REQUIRES_REVIEW: 'Posible actuación duplicada',
    FORMULA_REQUIRES_REVIEW: 'Fórmula pendiente de revisión',
    CASE_SCOPE_VERIFIED_AUTHOR_UNKNOWN: 'Actuación vinculada al expediente. Autor histórico desconocido.',
    MISSING_DESCRIPTION: 'Descripción ausente',
    BRANCH_UNVERIFIED: 'Sucursal sin acreditar',
    AMBIGUOUS_REFERENCE: 'Referencia ambigua',
    CANDIDATE_UNVERIFIED: 'Destino sin evidencia suficiente',
    CATALOG_EVIDENCE_CHANGED: 'El cotejo ya no coincide con el catálogo vigente. Analice el archivo nuevamente.',
  };
  private readonly selector = viewChild<ElementRef<HTMLInputElement>>('selector');
  private readonly tituloResultados = viewChild<ElementRef<HTMLHeadingElement>>('tituloResultados');
  private seleccion = 0;
  private file?: File;
  private envio?: Subscription;
  private consulta?: Subscription;
  private consultaGrupo?: Subscription;
  private actualizar?: Subscription;
  private vencimiento?: ReturnType<typeof setTimeout>;

  constructor() {
    this.session.contextChanges.pipe(takeUntilDestroyed()).subscribe(() => this.limpiar());
    inject(DestroyRef).onDestroy(() => this.limpiar(false));
    effect(() => {
      if (!this.session.canVisit(RUTA)) this.limpiar();
    });
  }

  async seleccionar(event: Event) {
    const input = event.target as HTMLInputElement;
    const file = input.files?.[0];
    if (!file || !this.session.canVisit(RUTA)) return;
    this.limpiar(false);
    const seleccion = this.seleccion;
    const extension = /\.(xlsx|xlsm)$/i.exec(file.name)?.[1]?.toLowerCase();
    if (!extension) {
      this.error.set('Seleccione un libro .xlsx o .xlsm.');
      return;
    }
    if (file.size < 4 || file.size > MAX_BYTES) {
      this.error.set('El archivo está vacío, incompleto o supera el límite de 20 MiB del lector histórico.');
      return;
    }
    this.validando.set(true);
    try {
      const firma = new Uint8Array(await file.slice(0, 4).arrayBuffer());
      if (seleccion !== this.seleccion || !this.session.canVisit(RUTA)) return;
      if (firma.join(',') !== '80,75,3,4') {
        this.error.set('El archivo no tiene la firma de un paquete Office Open XML.');
        return;
      }
      this.file = file;
      this.archivo.set({ nombre: file.name, bytes: file.size, tipo: extension.toUpperCase() });
    } catch {
      if (seleccion === this.seleccion) this.error.set('No se pudo leer el archivo seleccionado.');
    } finally {
      if (seleccion === this.seleccion) this.validando.set(false);
    }
  }

  analizar() {
    if (!this.file || this.analizando() || !this.session.canVisit(RUTA)) return;
    this.seleccion++;
    this.descartarResultados();
    this.error.set('');
    this.analizando.set(true);
    const seleccion = this.seleccion;
    this.envio = this.api.analizar(this.file).pipe(
      finalize(() => { if (seleccion === this.seleccion) this.analizando.set(false); }),
    ).subscribe({
      next: data => {
        if (!this.vigente(seleccion)) return;
        this.mostrarResumen(data);
        if (this.resumen()) this.cargarPagina();
      },
      error: error => { if (this.vigente(seleccion)) this.manejarError(error); },
    });
  }

  actualizarResumen() {
    this.verificarVigencia();
    const data = this.resumen();
    if (!data || this.actualizando() || !this.session.canVisit(RUTA)) return;
    const seleccion = this.seleccion;
    this.error.set('');
    this.actualizando.set(true);
    this.actualizar = this.api.resumen(data.id).pipe(
      finalize(() => { if (seleccion === this.seleccion) this.actualizando.set(false); }),
    ).subscribe({
      next: resumen => {
        if (this.vigente(seleccion) && this.resumen()?.id === data.id) this.mostrarResumen(resumen);
      },
      error: error => { if (this.vigente(seleccion)) this.manejarError(error); },
    });
  }

  cambiarSeccion(tipo: SeccionAnalisis) {
    this.navegar(tipo, null);
  }

  revisarRelacionado(numero: number, tipo: Exclude<SeccionAnalisis, 'expedientes' | 'correspondencias-agrupadas'>) {
    this.navegar(tipo, numero);
    this.tituloResultados()?.nativeElement.focus();
  }

  quitarExpediente() {
    this.navegar(this.seccion(), null);
    this.tituloResultados()?.nativeElement.focus();
  }

  volverAExpedientes() {
    this.navegar('expedientes', null);
    this.tituloResultados()?.nativeElement.focus();
  }

  private navegar(tipo: SeccionAnalisis, expediente: number | null) {
    if (this.seccion() === tipo && this.expedienteEnRevision() === expediente) return;
    if (this.seccion() === 'expedientes') {
      this.paginaExpedientes = this.pagina();
      this.filtroExpedientes = this.filtro();
    }
    this.seccion.set(tipo);
    this.expedienteEnRevision.set(expediente);
    this.filtro.set(tipo === 'expedientes' ? this.filtroExpedientes : '');
    this.pagina.set(tipo === 'expedientes' ? this.paginaExpedientes : 1);
    this.resultado.set(null);
    this.cargarPagina();
  }

  cambiarFiltro(filtro: string) {
    if (this.filtro() === filtro) return;
    this.filtro.set(filtro);
    this.pagina.set(1);
    this.resultado.set(null);
    this.cargarPagina();
  }

  cambiarPagina(pagina: number) {
    if (this.pagina() === pagina) return;
    this.pagina.set(pagina);
    this.cargarPagina();
  }

  cambiarTamano(tamano: number) {
    if (this.tamano() === tamano) return;
    this.tamano.set(tamano);
    this.paginaExpedientes = 1;
    this.pagina.set(1);
    this.cargarPagina();
  }

  cargarPagina() {
    this.verificarVigencia();
    const data = this.resumen();
    if (!data || !this.session.canVisit(RUTA)) return;
    this.descartarGrupo();
    this.consulta?.unsubscribe();
    this.error.set('');
    this.consultando.set(true);
    const seleccion = this.seleccion;
    this.consulta = this.api.pagina(data.id, this.seccion(), this.pagina() - 1, this.tamano(), this.parametros()).pipe(
      finalize(() => { if (seleccion === this.seleccion) this.consultando.set(false); }),
    ).subscribe({
      next: pagina => {
        if (this.vigente(seleccion) && this.resumen()?.id === data.id) this.resultado.set(pagina);
      },
      error: error => {
        if (!this.vigente(seleccion)) return;
        this.resultado.set(null);
        this.manejarError(error);
      },
    });
  }

  revisarGrupo(numero: number) {
    this.descartarGrupo();
    this.leerGrupo(numero, grupo => this.grupo.set(grupo));
  }

  elegirDestino(valor: string) {
    const id = Number(valor);
    this.destino.set(id === this.grupo()?.selectableDestinationId ? id : null);
    this.simulacion.set(null);
    this.simulada.set(false);
  }

  prepararSimulacion() {
    this.verificarVigencia();
    const grupo = this.grupo();
    if (!grupo || this.consultandoGrupo()) return;
    this.simulacion.set(this.decision(grupo));
    this.simulada.set(false);
  }

  confirmarSimulacion() {
    const esperada = this.simulacion();
    const grupo = this.grupo();
    if (!grupo || !esperada || this.consultandoGrupo() || this.simulada()) return;
    this.leerGrupo(grupo.group.number, actual => {
      if (this.simulacion() !== esperada) return;
      const decision = this.decision(actual);
      this.grupo.set(actual);
      if (!decision || JSON.stringify(decision) !== JSON.stringify(esperada)) {
        this.elegirDestino('');
        this.error.set('El destino o las celdas de la simulación cambiaron. Revise el grupo nuevamente.');
        return;
      }
      this.simulada.set(true);
    });
  }

  private decision(grupo: DetalleGrupoCatalogo): SimulacionCatalogo | null {
    const destino = grupo.candidates.find(candidato =>
      candidato.id === this.destino() && candidato.id === grupo.selectableDestinationId);
    const celdas = grupo.cells.filter(celda => celda.blockedReason === null);
    return destino && celdas.length > 0 && celdas.length === grupo.group.eligible ? { destino, celdas } : null;
  }

  private leerGrupo(numero: number, usar: (grupo: DetalleGrupoCatalogo) => void) {
    this.verificarVigencia();
    const data = this.resumen();
    const seleccion = this.seleccion;
    if (!data || !this.vigente(seleccion) || this.seccion() !== 'correspondencias-agrupadas') return;
    this.error.set('');
    this.consultandoGrupo.set(true);
    this.consultaGrupo = this.api.detalleGrupo(data.id, numero).pipe(
      finalize(() => this.consultandoGrupo.set(false)),
    ).subscribe({
      next: grupo => {
        this.verificarVigencia();
        if (this.vigente(seleccion) && this.resumen()?.id === data.id) usar(grupo);
      },
      error: error => { if (this.vigente(seleccion)) this.manejarError(error); },
    });
  }

  private descartarGrupo() {
    this.consultaGrupo?.unsubscribe();
    this.grupo.set(null);
    this.destino.set(null);
    this.simulacion.set(null);
    this.simulada.set(false);
  }

  private parametros(): FiltrosAnalisis {
    const filtros: FiltrosAnalisis = {};
    const expediente = this.expedienteEnRevision();
    if (expediente !== null) filtros.caseNumber = expediente;
    const filtro = this.filtro();
    if (!filtro) return filtros;
    switch (this.seccion()) {
      case 'expedientes': filtros.reviewOnly = true; break;
      case 'actuaciones': filtros.status = filtro; break;
      case 'incidencias': filtros.severity = filtro; break;
      case 'referencias-catalogo': filtros.comparison = filtro; break;
    }
    return filtros;
  }

  verificarVigencia() {
    const data = this.resumen();
    if (data && Date.parse(data.expiresAt) <= Date.now()) this.noDisponible();
  }

  origen({ sheet, row, column }: PosicionHistorica): string {
    if (!sheet) return 'Archivo';
    return 'Hoja ' + sheet + (row ? ', fila ' + row : '') + (column ? ', columna ' + column : '');
  }

  motivo(codigo: string): string {
    return this.mensajes[codigo] ?? (/^[A-Z0-9_]+$/.test(codigo) ? codigo.replaceAll('_', ' ') : 'Revisar origen');
  }

  limpiar(borrarSelector = true) {
    this.seleccion++;
    this.envio?.unsubscribe();
    this.analizando.set(false);
    this.descartarResultados();
    this.file = undefined;
    this.archivo.set(null);
    this.error.set('');
    this.validando.set(false);
    const input = this.selector()?.nativeElement;
    if (borrarSelector && input) input.value = '';
  }

  private vigente(seleccion: number) {
    return seleccion === this.seleccion && this.session.canVisit(RUTA);
  }

  private mostrarResumen(data: ResumenAnalisis) {
    clearTimeout(this.vencimiento);
    const fin = Date.parse(data.expiresAt);
    if (!Number.isFinite(fin) || fin <= Date.now()) {
      this.noDisponible();
      return;
    }
    this.resumen.set(data);
    this.vencimiento = setTimeout(() => this.verificarVigencia(), fin - Date.now());
  }

  private descartarResultados() {
    this.descartarGrupo();
    this.consulta?.unsubscribe();
    this.actualizar?.unsubscribe();
    clearTimeout(this.vencimiento);
    this.consultando.set(false);
    this.actualizando.set(false);
    this.resumen.set(null);
    this.resultado.set(null);
    this.seccion.set('expedientes');
    this.filtro.set('');
    this.expedienteEnRevision.set(null);
    this.paginaExpedientes = 1;
    this.filtroExpedientes = '';
    this.pagina.set(1);
  }

  private noDisponible() {
    this.descartarResultados();
    this.error.set('El análisis venció o ya no está disponible. Puede analizar el archivo de nuevo.');
  }

  manejarError(error: unknown) {
    const http = error instanceof ApiError ? error.response : error;
    const codigo = http instanceof HttpErrorResponse ? http.error?.code : undefined;
    if (http instanceof HttpErrorResponse) {
      switch (http.status) {
        case 401: this.limpiar(); this.error.set('La sesión terminó. Inicie sesión de nuevo.'); return;
        case 403:
          this.limpiar();
          if (codigo === 'HISTORICAL_ACCESS_REQUIRED' || codigo === 'ANALYSIS_CONTEXT_CHANGED') {
            this.session.denyHistoricalExcel();
            void this.router.navigateByUrl('/acceso-denegado', { replaceUrl: true });
          } else {
            this.error.set('La solicitud fue rechazada. Verifique su sesión y sus permisos antes de reintentar.');
          }
          return;
        case 404: this.noDisponible(); return;
        case 413:
          this.error.set(codigo === 'WORKBOOK_RESOURCE_LIMIT'
            ? 'El contenido supera los límites de análisis. Seleccione un libro más pequeño.'
            : 'El archivo supera 20 MiB. Seleccione otro libro.');
          return;
        case 415: this.error.set('El formato del archivo es incompatible. Seleccione un libro XLSX o XLSM válido.'); return;
        case 422: this.error.set('No se pudo interpretar la estructura del libro. Revise el archivo y vuelva a seleccionarlo.'); return;
        case 429: this.error.set('La capacidad de análisis está ocupada. Espere y vuelva a intentar.'); return;
        case 409: this.limpiar(); this.error.set('El contexto cambió. Seleccione nuevamente el archivo.'); return;
      }
    }
    this.error.set('No se pudo completar la solicitud de análisis. Vuelva a intentar.');
  }
}
