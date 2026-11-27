import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { Subject } from 'rxjs';
import { Session } from '../../core/services/session';
import { AnalisisHistoricoApi } from './analisis-historico-api';
import { RevisionActuacionesPendientes } from './revision-actuaciones-pendientes';

describe('Revisión de actuaciones históricas en laboratorio', () => {
  const route = '/api/importaciones/excel-abogado/analisis/migracion-laboratorio/actuaciones-pendientes';
  const changes = new Subject<void>();
  const item = { id: 'pendiente-sintetica', reason: 'AUTHOR_UNKNOWN', caseId: 31 };
  const cell = { type: 'STRING', text: '  Evidencia sintética  ' };
  const proof = { id: 'prueba-sintetica', fingerprint: 'a'.repeat(64), branch: 'A', correlativo: 101,
    caseId: 31, author: 'Autor sintético', authorId: 20, associationDigest: 'a'.repeat(64), authorDigest: 'b'.repeat(64) };

  beforeEach(() => TestBed.configureTestingModule({ providers: [
    provideHttpClient(), provideHttpClientTesting(), AnalisisHistoricoApi,
    { provide: Session, useValue: { canVisit: () => true, contextChanges: changes } },
  ] }));

  function open(blocker: string | null) {
    const fixture = TestBed.createComponent(RevisionActuacionesPendientes);
    const http = TestBed.inject(HttpTestingController);
    const component = fixture.componentInstance;
    http.expectOne(route + '/revision').flush({ enabled: true });
    component.toggle();
    http.expectOne(route + '?page=0').flush([item]);
    component.select(item.id, 0, false);
    http.expectOne(route + '/' + item.id).flush({ pending: item,
      source: { date: cell, description: cell, identityEvidence: [] } });
    http.expectOne(route + '/' + item.id + '/revision?page=0')
      .flush({ proof: blocker ? null : proof, blocker, writeAllowed: true, resolved: false, events: [] });
    fixture.detectChanges();
    return { fixture, http, component };
  }

  it('oculta la revisión con la capacidad apagada', () => {
    const fixture = TestBed.createComponent(RevisionActuacionesPendientes);
    const http = TestBed.inject(HttpTestingController);
    http.expectOne(route + '/revision').flush({ enabled: false });
    fixture.detectChanges();
    expect(fixture.nativeElement.textContent).not.toContain('Revisar actuaciones pendientes');
    http.verify();
  });

  it('exige confirmación y conserva la solicitud al reintentar una confirmación incierta', () => {
    const { fixture, http, component } = open(null);
    expect(fixture.nativeElement.textContent).toContain('Autor histórico');
    expect(fixture.nativeElement.textContent).toContain('  Evidencia sintética  ');
    component.decide('MIGRAR');
    http.expectNone('/api/auth/csrf');
    component.confirmed.set(true);
    const submit = () => {
      component.decide('MIGRAR');
      http.expectOne('/api/auth/csrf').flush(null);
      return http.expectOne({ method: 'POST', url: route + '/' + item.id + '/revision' });
    };
    const first = submit();
    expect(first.request.body).toMatchObject({ proofId: proof.id, fingerprint: proof.fingerprint, confirmed: true });
    first.flush(null, { status: 503, statusText: 'No disponible' });
    const second = submit();
    expect(second.request.body).toEqual(first.request.body);
    changes.next();
    expect(second.cancelled).toBe(true);
    expect(component.detail()).toBeNull();
    expect(component.items()).toEqual([]);
    http.expectOne(route + '/revision').flush({ enabled: false });
    http.verify();
  });

  it('mantiene pendiente la actuación sin autor acreditado y permite rechazar con motivo', () => {
    const { fixture, component, http } = open('PENDING_AUTHOR_UNVERIFIED');
    expect(fixture.nativeElement.textContent).toContain('Falta acreditar la autoría vigente');
    component.confirmed.set(true);
    component.decide('MIGRAR');
    http.expectNone('/api/auth/csrf');
    component.reason.set('AUTORIA_INSUFICIENTE');
    component.decide('RECHAZAR');
    http.expectOne('/api/auth/csrf').flush(null);
    const decision = http.expectOne({ method: 'POST', url: route + '/' + item.id + '/revision' });
    expect(decision.request.body).toMatchObject({ decision: 'RECHAZAR', reason: 'AUTORIA_INSUFICIENTE', proofId: null });
    decision.flush(null, { status: 403, statusText: 'Denegado' });
    expect(component.detail()).toBeNull();
    http.verify();
  });
});
