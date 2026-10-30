import { Injectable, computed, signal } from '@angular/core';
import { PROFILES } from '../../mocks/data';
@Injectable({ providedIn: 'root' })
export class Session {
  readonly profiles = PROFILES;
  readonly profile = signal(PROFILES[0]);
  readonly admin = computed(() => this.profile().rol === 'Admin');
  readonly global = computed(
    () => this.admin() || ['Gerencia general', 'Auditoria'].includes(this.profile().rol),
  );
  readonly editor = computed(
    () =>
      this.admin() ||
      ['Asistente', 'Asesor legal', 'Gerente de sucursal', 'Jefe de operaciones'].includes(
        this.profile().rol,
      ),
  );
  select(id: number) {
    this.profile.set(PROFILES.find((p) => p.id === id) ?? PROFILES[0]);
  }
}
