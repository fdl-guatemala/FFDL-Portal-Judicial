package com.ffdl.webjudicial.historico;

import java.util.*;
import org.junit.jupiter.api.Test;
import com.ffdl.webjudicial.historico.dto.HistoricalEligibilityInputs;
import com.ffdl.webjudicial.historico.dto.HistoricalEligibilityInputs.*;
import com.ffdl.webjudicial.historico.dto.HistoricalEligibilityReport.Status;
import static com.ffdl.webjudicial.historico.dto.HistoricalPlanningInputs.hash;
import static org.assertj.core.api.Assertions.*;

class HistoricalNullableCompatibilityTests {
    final HistoricalEligibilityTests f=new HistoricalEligibilityTests();
    HistoricalEligibilityInputs facts(byte[] bytes,boolean current){var a=f.approval();var flags=new TreeMap<>(a.flags());flags.remove("cancelado");flags.remove("transaccion");return f.facts(bytes,f.catalogs(current),new CaseApproval(a.catalogIds(),null,flags,true,null));}
    HistoricalEligibilityInputs compatible(HistoricalEligibilityInputs i,Set<String> columns){return new HistoricalEligibilityInputs(i.catalogs(),i.approvals(),i.authenticatedActorRef(),i.reviewedPersistenceContractRef(),new SchemaCompatibility(i.catalogs().fingerprint(),columns));}
    @Test void nullYEstadoDesconocidoSonReadySoloConContratoActualVerificado()throws Exception{try(var w=f.book()){var bytes=f.fixture.bytes(w);var i=facts(bytes,true);var p=f.plan(bytes,compatible(i,Set.of("cancelado","transaccion","estado_id")));assertThat(f.first(p).status()).isEqualTo(Status.READY);assertThat(f.first(p).information()).contains("JUDICIAL_STATE_UNKNOWN_NULL_PRESERVED","cancelado:UNKNOWN_NULL_PRESERVED_COMPATIBLE","transaccion:UNKNOWN_NULL_PRESERVED_COMPATIBLE");assertThat(p).isEqualTo(f.plan(bytes,compatible(i,Set.of("cancelado","transaccion","estado_id"))));}}
    @Test void ausenciaDeEvidenciaDeEsquemaNoSeSustituyePorSuposicion()throws Exception{try(var w=f.book()){var bytes=f.fixture.bytes(w);var p=f.plan(bytes,facts(bytes,true));assertThat(f.first(p).status()).isNotEqualTo(Status.READY);assertThat(f.first(p).persistenceIssues()).contains("JUDICIAL_STATE_DECISION_REQUIRED","cancelado:NULL_PRESERVED_CURRENT_MODEL_INCOMPATIBLE");}}
    @Test void capturaAntiguaNoCertificaNullable()throws Exception{try(var w=f.book()){var bytes=f.fixture.bytes(w);var i=compatible(facts(bytes,false),Set.of("cancelado","transaccion","estado_id"));assertThat(i.permitsNull("estado_id")).isFalse();assertThat(f.first(f.plan(bytes,i)).status()).isNotEqualTo(Status.READY);}}
    @Test void catalogoDistintoInvalidaHechosDeEsquema()throws Exception{try(var w=f.book()){var bytes=f.fixture.bytes(w);var i=facts(bytes,true);var bad=new HistoricalEligibilityInputs(i.catalogs(),i.approvals(),i.authenticatedActorRef(),i.reviewedPersistenceContractRef(),new SchemaCompatibility(hash("otro catalogo"),Set.of("cancelado","transaccion","estado_id")));assertThat(f.first(f.plan(bytes,bad)).technicalIssues()).contains("SCHEMA_EVIDENCE_CHANGED_OR_NOT_BOUND_TO_CATALOG");}}
}
