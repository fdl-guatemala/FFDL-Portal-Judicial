// Test-only identities. Never imported by application code.
import { Service, computed, signal } from '@angular/core';
import { PROFILES } from '../../mocks/data';
import { Entity } from '../models/prototype';
import { globalScope, permittedDestination, readRecords, writeEntity } from './permissions';
import { Subject, of } from 'rxjs';

@Service()
export class TestSession {
  readonly contextChanges = new Subject<void>();
  readonly contextChanging = signal(false);
  readonly preview = signal(null);
  readonly readOnly = signal(false);
  readonly connectionError = signal('');
  readonly logoutPending = signal(false);
  readonly logoutInProgress = signal(false);
  retryRecovery() {}
  retryLogout() {}
  readonly profile = signal(PROFILES[0]);
  readonly user = computed(() => this.profile());
  readonly authenticated = signal(true);
  readonly admin = computed(() => this.authenticated() && this.profile().rol === 'Admin');
  readonly global = computed(() => this.authenticated() && globalScope(this.profile()));
  readonly reader = computed(() => this.authenticated() && readRecords(this.profile()));
  readonly editor = computed(() => this.canWrite('casos'));
  readonly branchLabel = computed(() =>
    this.global() ? 'Alcance global' : `Sucursal ${this.profile().sucursalId}`,
  );
  valid() {
    return this.authenticated();
  }
  restore() {
    return of(this.valid());
  }
  canWrite(entity: Entity, creating = false) {
    return (
      !this.readOnly() && this.authenticated() && writeEntity(this.profile(), entity, creating)
    );
  }
  canVisit(url: string) {
    return this.authenticated() && permittedDestination(url, this.profile());
  }
  destination(candidate: string | null) {
    return candidate && this.canVisit(candidate)
      ? candidate
      : this.reader()
        ? '/dashboard'
        : '/sucursales';
  }
  logout() {
    this.authenticated.set(false);
  }
  select(id: number) {
    this.profile.set(PROFILES.find((p) => p.id === id) ?? PROFILES[0]);
  }
}
