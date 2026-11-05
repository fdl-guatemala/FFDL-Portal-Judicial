import { Injectable, computed, inject, signal } from '@angular/core';
import { AuditEntry, Entity, Row } from '../models/prototype';
import { AUDIT_MOCKS, MOCKS } from '../../mocks/data';
import { Session } from './session';
@Injectable({ providedIn: 'root' })
export class MockStore {
  readonly session = inject(Session);
  private readonly data = signal(structuredClone(MOCKS));
  readonly audit = signal<AuditEntry[]>(structuredClone(AUDIT_MOCKS));
  readonly notice = signal('');
  readonly cases = computed(() => this.list('casos'));
  list(key: Entity): Row[] {
    if (!this.session.authenticated()) return [];
    if (
      ![
        'usuarios',
        'roles',
        'sucursales',
        'estados',
        'oficiales',
        'tipos-juicio',
        'tipos-garantia',
      ].includes(key) &&
      !this.session.reader()
    )
      return [];
    const rows = this.data()[key];
    if (
      [
        'usuarios',
        'roles',
        'sucursales',
        'estados',
        'oficiales',
        'tipos-juicio',
        'tipos-garantia',
      ].includes(key)
    )
      return key === 'usuarios' && !this.session.admin() ? [] : rows;
    if (key === 'grupos')
      return this.session.global()
        ? rows
        : rows.filter((g) => this.cases().some((c) => c['grupoId'] === g.id));
    if (this.session.global()) return rows;
    if (key === 'casos')
      return rows.filter((r) => r['sucursalId'] === this.session.profile().sucursalId);
    return rows.filter((r) => this.cases().some((c) => c.id === r['casoId']));
  }
  find(key: Entity, id: number) {
    return this.list(key).find((r) => r.id === id);
  }
  label(key: Entity, id: unknown): string {
    const row = this.find(key, Number(id));
    return row
      ? String(row['nombre'] ?? row['noExpediente'] ?? row['codigo'] ?? `#${row.id}`)
      : `#${id}`;
  }
  canWrite(key: Entity, creating = false) {
    return this.session.canWrite(key, creating);
  }
  save(key: Entity, value: Omit<Row, 'id'>, id?: number): Row {
    if (!this.canWrite(key, !id))
      throw new Error('El perfil de demostración no permite esta operación.');
    const previous = id ? this.find(key, id) : null;
    if (id && !previous) throw new Error('Registro inexistente o fuera de su sucursal.');
    const row: Row = {
      ...previous,
      ...value,
      id: id ?? Math.max(0, ...this.data()[key].map((r) => r.id)) + 1,
    };
    delete row['contrasena'];
    if (key === 'casos' && !this.session.global())
      row['sucursalId'] = this.session.profile().sucursalId;
    if (['demandados', 'actuaciones', 'documentos'].includes(key)) {
      if (!this.find('casos', Number(row['casoId'])))
        throw new Error('Seleccione un expediente accesible.');
      if (
        row['demandadoId'] &&
        this.find('demandados', Number(row['demandadoId']))?.['casoId'] !== row['casoId']
      )
        throw new Error('El demandado debe pertenecer al expediente seleccionado.');
    }
    const now = new Date().toISOString();
    if (key === 'casos') row['actualizadoEn'] = now;
    if (['casos', 'grupos', 'demandados'].includes(key))
      row['version'] = Number(previous?.['version'] ?? -1) + 1;
    if (key === 'usuarios' && !id) row['creadoEn'] = now;
    if (key === 'actuaciones') row['usuarioId'] = this.session.profile().id;
    if (key === 'documentos') {
      row['subidoPor'] = this.session.profile().id;
      row['subidoEn'] = now;
    }
    this.data.update((data) => ({
      ...data,
      [key]: id ? data[key].map((r) => (r.id === id ? row : r)) : [...data[key], row],
    }));
    this.audit.update((items) => [
      {
        id: Math.max(0, ...items.map((a) => a.id)) + 1,
        usuarioId: this.session.profile().id,
        accion: id ? 'EDITAR' : 'CREAR',
        tabla: key,
        registroId: row.id,
        valorAnterior: previous ?? null,
        valorNuevo: row,
        fecha: now,
      },
      ...items,
    ]);
    this.notice.set(
      'Operación simulada: datos guardados solo en memoria. Se perderán al recargar.',
    );
    return row;
  }
}
