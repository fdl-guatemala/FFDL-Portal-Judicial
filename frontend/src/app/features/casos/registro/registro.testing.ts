import { Registro } from './registro';
import { RegistroRespuesta } from '../../../core/models/registro-api';
import { of } from 'rxjs';

export const consultaExpedientesVacia = {
  pagina: () => of({ filas: [], total: 0, pagina: 1, hayRegistros: false }),
  filtros: () => of({ sucursalId: [], estadoId: [], tipoJuicioId: [] }),
};

export const catalogueFixture = {
  juzgadoId: [],
  sucursalId: [
    { id: 1, codigo: 'A', nombre: 'Sucursal real A' },
    { id: 2, codigo: 'B', nombre: 'Sucursal real B' },
  ],
  estadoId: [{ id: 1, nombre: 'En proceso', esFinal: false }],
  tipoGarantiaId: [{ id: 1, nombre: 'Garantía' }],
  tipoJuicioId: [{ id: 1, nombre: 'Juicio' }],
  oficialId: [{ id: 1, nombre: 'Oficial' }],
};
export const registrationFixture: RegistroRespuesta = {
  caso: {
    id: 80,
    sucursalId: 1,
    correlativo: 10,
    grupoId: null,
    noAsistenciaFinanciera: null,
    tipoGarantiaId: null,
    fechaTrasladoJuridico: '2026-11-04',
    juzgado: null,
    juzgadoId: null,
    noProceso: null,
    transaccion: false,
    noExpediente: 'REAL-10',
    oficialId: null,
    tipoJuicioId: null,
    estadoId: null,
    fechaPresentacionDemanda: null,
    demandaPresentada: false,
    conLugar: false,
    oficiosEntregadosJuzgado: false,
    oficiosBancosPresentados: false,
    oficioSalarioPresentado: false,
    cancelado: false,
    desistido: false,
    archivado: false,
    actualizadoEn: '2026-11-04T10:00:00',
    version: 0,
  },
  grupo: null,
  demandados: [
    {
      id: 90,
      casoId: 80,
      nombre: 'Persona real',
      montoDemanda: null,
      capital: 100,
      gastosAdministrativos: 20,
      mora: 5,
      saldoSistema: 125,
      gastosCobranza: 350,
      costasProcesales: 500,
      edictos: 3,
      totalCobrar: 978,
      origenDatos: null,
      referenciaOrigen: null,
      version: 0,
    },
  ],
};
export function fillRegistration(component: Registro) {
  component.caso.patchValue({
    sucursalId: 1,
    correlativo: 10,
    fechaTrasladoJuridico: '2026-11-04',
    noExpediente: 'REAL-10',
  });
  component.demandados.at(0).patchValue({
    nombre: 'Persona real',
    capital: '100.00',
    gastosAdministrativos: '20',
    mora: '5',
    edictos: '3',
  });
}
