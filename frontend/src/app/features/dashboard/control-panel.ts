import { HttpClient } from '@angular/common/http';
import { DecimalPipe } from '@angular/common';
import { Component, Service, inject, signal } from '@angular/core';
import { RouterLink } from '@angular/router';
import { catchError, forkJoin, of } from 'rxjs';
import { PageHeader } from '../../components/page-header/page-header';
import { API_BASE_URL, apiUrl } from '../../core/http/api-config';
import { CasoDto, DemandadoDto } from '../../core/models/expediente-api';
import { ActuacionLectura } from '../../core/models/actuaciones-api';
import { DocumentoMetadatos } from '../../core/services/ficha-api';
import { SucursalDto } from '../../core/services/sucursal-api';

@Component({
  imports: [PageHeader, RouterLink, DecimalPipe],
  templateUrl: './control-panel.html',
  styleUrl: './control-panel.scss',
})
export class ControlPanel {
  private readonly http = inject(HttpClient);
  private readonly base = inject(API_BASE_URL);
  readonly loading = signal(true);
  readonly error = signal('');
  readonly cases = signal<CasoDto[]>([]);
  readonly defendants = signal<DemandadoDto[]>([]);
  readonly acts = signal<ActuacionLectura[]>([]);
  readonly docs = signal<DocumentoMetadatos[]>([]);
  readonly branchesData = signal<SucursalDto[]>([]);

  constructor() {
    forkJoin({
      casos: this.http.get<CasoDto[]>(apiUrl(this.base, 'casos')).pipe(catchError(() => of([] as CasoDto[]))),
      demandados: this.http.get<DemandadoDto[]>(apiUrl(this.base, 'demandados')).pipe(catchError(() => of([] as DemandadoDto[]))),
      actuaciones: this.http.get<ActuacionLectura[]>(apiUrl(this.base, 'actuaciones')).pipe(catchError(() => of([] as ActuacionLectura[]))),
      documentos: this.http.get<DocumentoMetadatos[]>(apiUrl(this.base, 'documentos')).pipe(catchError(() => of([] as DocumentoMetadatos[]))),
      sucursales: this.http.get<SucursalDto[]>(apiUrl(this.base, 'sucursales')).pipe(catchError(() => of([] as SucursalDto[]))),
    }).subscribe({
      next: (data) => { this.cases.set(data.casos); this.defendants.set(data.demandados); this.acts.set(data.actuaciones); this.docs.set(data.documentos); this.branchesData.set(data.sucursales); this.loading.set(false); },
      error: () => { this.error.set('No fue posible cargar los indicadores autorizados.'); this.loading.set(false); },
    });
  }
  readonly kpis = () => [
    { name: 'Expedientes', count: this.cases().length, note: 'Total autorizado' },
    { name: 'Demandados', count: this.defendants().length, note: 'Fichas individuales' },
    { name: 'Actuaciones', count: this.acts().length, note: 'Registros históricos' },
    { name: 'Documentos', count: this.docs().length, note: 'Metadatos registrados' },
  ];
  readonly branches = () => {
    const rows = this.branchesData().map((branch) => ({ id: branch.id, name: branch.nombre, count: this.cases().filter((c) => c.sucursalId === branch.id).length }));
    const max = Math.max(1, ...rows.map((r) => r.count));
    return rows.filter((r) => r.count > 0).sort((a,b) => b.count-a.count).map((r) => ({ ...r, width: r.count/max*100 }));
  };
  readonly pending = () => this.cases().slice().sort((a,b) => b.id-a.id).slice(0,5).map((c) => ({ id:c.id, number:c.correlativo || c.id, description:c.ultimaGestion ?? (c.demandaPresentada ? 'Demanda presentada' : 'Revisar actualización'), done:c.demandaPresentada, }));
}
