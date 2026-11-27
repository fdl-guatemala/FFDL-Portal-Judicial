package com.ffdl.webjudicial.historico;

import java.util.*;
import org.junit.jupiter.api.Test;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import com.ffdl.webjudicial.historico.dto.*;
import com.ffdl.webjudicial.historico.dto.HistoricalEligibilityInputs.*;
import com.ffdl.webjudicial.historico.dto.HistoricalEligibilityReport.*;
import com.ffdl.webjudicial.historico.dto.HistoricalBatchReport.*;
import com.ffdl.webjudicial.historico.service.*;
import static com.ffdl.webjudicial.historico.dto.HistoricalPlanningInputs.hash;
import static org.assertj.core.api.Assertions.*;

/** IDs de un inventario SINTETICO aislado, nunca correspondencias de la base real. */
class HistoricalEligibilityTests {
    final HistoricalMoraNormalizationTests fixture=new HistoricalMoraNormalizationTests();
    final String actor=hash("actor"),contract=hash("synthetic-reviewed-contract");
    XSSFWorkbook book(){var w=fixture.book("1");var h=w.getSheetAt(0).getRow(0);var r=w.getSheetAt(0).getRow(1);
        String[] labels={"Demandados","Juzgado","Tipo de Juicio","Tipo de Garantia","Oficial"};
        String[] values={"Persona Sintetica","Juzgado sintetico","Juicio sintetico","Garantia sintetica","Oficial sintetico"};
        for(int i=0;i<labels.length;i++){h.createCell(14+i).setCellValue(labels[i]);r.createCell(14+i).setCellValue(values[i]);}return w;}
    CatalogSnapshot catalogs(boolean current){return new CatalogSnapshot(hash("synthetic-readonly-snapshot"),fixture.now,current,Map.of(
            "sucursales",Map.of(106,"Sucursal sintetica"),"juzgados",Map.of(101,"Juzgado sintetico"),"tipos_juicio",Map.of(102,"Juicio sintetico"),"tipos_garantia",Map.of(103,"Garantia sintetica"),"oficiales",Map.of(104,"Oficial sintetico"),"estados",Map.of(105,"Estado sintetico")));}
    Map<String,Boolean> flags(){var map=new TreeMap<String,Boolean>();HistoricalEligibilityPlanner.FLAGS.keySet().forEach(k->map.put(k,false));return map;}
    CaseApproval approval(){return new CaseApproval(Map.of("juzgados",101,"tipos_juicio",102,"tipos_garantia",103,"oficiales",104),105,flags(),true,null);}
    HistoricalBatchReport baseline(byte[] input){return fixture.preview(input,fixture.ledger).batch();}
    HistoricalEligibilityInputs facts(byte[] input,CatalogSnapshot catalog,CaseApproval approval){var p=baseline(input);return new HistoricalEligibilityInputs(catalog,new Approvals(p.sourceSnapshot(),catalog.fingerprint(),hash("synthetic-reviewer"),Map.of(p.eligibility().cases().getFirst().sourceId(),approval)),actor,contract);}
    HistoricalBatchReport plan(byte[] input,HistoricalEligibilityInputs facts){String branch=hash("postgresql:127.0.0.1:5433/webjudicial/public.sucursales/106");return fixture.planner.preview(input,"fixture","",new com.ffdl.webjudicial.historico.dto.HistoricalPlanningInputs.BranchCatalog(Map.of("Sucursal sintetica",branch)),new com.ffdl.webjudicial.historico.dto.HistoricalPlanningInputs.Inventory(hash("synthetic-readonly"),fixture.now,Map.of(branch,List.of())),fixture.ledger,actor,fixture.now,facts).batch();}
    Assessment first(HistoricalBatchReport p){return p.eligibility().cases().getFirst();}
    @Test void readyEsAlcanzableSoloConInventarioYAprobacionesCompletas()throws Exception {try(var w=book()){
        byte[] b=fixture.bytes(w);var p=plan(b,facts(b,catalogs(true),approval()));assertThat(first(p).status()).isEqualTo(Status.READY);
        assertThat(p.changes()).filteredOn(c->c.kind()==Kind.CASO).singleElement().satisfies(c->assertThat(c.state()).isEqualTo(State.READY));
        assertThat(first(p).reasons()).isEmpty();assertThat(first(p).information()).contains("DRY_RUN_ONLY_WRITES_REMAIN_DISABLED");
        assertThatThrownBy(()->HistoricalBatchSafety.requireDryRun(false,true)).isInstanceOf(IllegalStateException.class);
    }}
    @Test void origenValidadoSinDecisionesSigueReviewPendientePersistencia()throws Exception {try(var w=book()){
        var p=baseline(fixture.bytes(w));assertThat(first(p).status()).isEqualTo(Status.VALIDATED_PENDING_PERSISTENCE);assertThat(first(p).sourceState()).isEqualTo("VALIDATED");assertThat(p.changes()).allMatch(c->c.state()!=State.READY);
    }}
    @Test void contradiccionFinancieraConservaReviewAunqueLosCatalogosEstenResueltos()throws Exception {try(var w=book()){
        w.getSheetAt(0).getRow(1).getCell(12).getCTCell().setV("999");byte[] b=fixture.bytes(w);var p=plan(b,facts(b,catalogs(true),approval()));assertThat(first(p).status()).isEqualTo(Status.REVIEW_SOURCE);assertThat(first(p).sourceIssues()).contains("ORIGINAL_TOTAL_REQUIRES_MANUAL_REVIEW");
    }}
    @Test void idsAusentesDelInventarioNoProducenFalsosReady()throws Exception {try(var w=book()){
        byte[] b=fixture.bytes(w);var good=approval();var map=new TreeMap<>(good.catalogIds());map.put("juzgados",9999);
        var bad=new CaseApproval(map,good.stateId(),good.flags(),true,null);var p=plan(b,facts(b,catalogs(true),bad));assertThat(first(p).status()).isEqualTo(Status.BLOCKED_TECHNICAL);assertThat(first(p).technicalIssues()).contains("juzgados:APPROVED_ID_NOT_IN_DATABASE_SNAPSHOT");
    }}
    @Test void coincidenciaExactaDeNombreEsPropuestaNoAprobacion()throws Exception {try(var w=book()){
        byte[] b=fixture.bytes(w);var a=approval();var p=plan(b,facts(b,catalogs(true),new CaseApproval(Map.of(),a.stateId(),a.flags(),true,null)));
        assertThat(first(p).status()).isEqualTo(Status.VALIDATED_PENDING_PERSISTENCE);assertThat(first(p).catalogs()).allMatch(c->c.verifiedId()==null&&c.candidates().size()==1);
    }}
    @Test void catalogoIncompletoMantieneCorrespondenciasPendientes()throws Exception {try(var w=book()){
        byte[] b=fixture.bytes(w);var c=new CatalogSnapshot(hash("empty-synthetic-db"),fixture.now,true,Map.of("sucursales",Map.of(106,"Sucursal sintetica"),"estados",Map.of(105,"Estado sintetico")));var a=approval();
        var p=plan(b,facts(b,c,new CaseApproval(Map.of(),a.stateId(),a.flags(),true,null)));assertThat(first(p).status()).isEqualTo(Status.VALIDATED_PENDING_PERSISTENCE);assertThat(first(p).catalogsState()).isEqualTo("PENDING");
    }}
    @Test void estadoSinDecisionOSinCorrespondenciaNoEsReady()throws Exception {try(var w=book()){
        byte[] b=fixture.bytes(w);var a=approval();for(Integer state:Arrays.asList(null,9999)){
            var p=plan(b,facts(b,catalogs(true),new CaseApproval(a.catalogIds(),state,a.flags(),true,null)));assertThat(first(p).status()).isNotEqualTo(Status.READY);
        }
    }}
    @Test void flagsAusentesNoSeAsumenFalse()throws Exception {try(var w=book()){
        byte[] b=fixture.bytes(w);var a=approval();var f=new TreeMap<>(a.flags());f.remove("con_lugar");
        var p=plan(b,facts(b,catalogs(true),new CaseApproval(a.catalogIds(),a.stateId(),f,true,null)));assertThat(first(p).persistenceIssues()).contains("con_lugar:BOOLEAN_OR_ABSENCE_POLICY_REQUIRED");assertThat(first(p).status()).isNotEqualTo(Status.READY);
    }}
    @Test void aprobacionNoPuedeContradecirBooleanoExplicito()throws Exception {try(var w=book()){
        w.getSheetAt(0).getRow(0).createCell(19).setCellValue("Cancelado");w.getSheetAt(0).getRow(1).createCell(19).setCellValue(true);
        byte[] b=fixture.bytes(w);var p=plan(b,facts(b,catalogs(true),approval()));assertThat(first(p).sourceIssues()).contains("cancelado:APPROVAL_CONTRADICTS_EXPLICIT_SOURCE");assertThat(first(p).status()).isEqualTo(Status.REVIEW_SOURCE);
    }}
    @Test void formulaDeFechaHistoricaEsNullConProcedenciaSinBloquear()throws Exception {try(var w=book()){
        w.getSheetAt(0).getRow(0).createCell(19).setCellValue("Fecha de actualizacion");w.getSheetAt(0).getRow(1).createCell(19).setCellFormula("'FICHA_PRIVADA'!B8");
        byte[] b=fixture.bytes(w);var p=plan(b,facts(b,catalogs(true),approval()));var d=p.feasibility().cases().getFirst().historicalUpdated();
        assertThat(d.value()).isNull();assertThat(d.originalFormula()).isEqualTo("'FICHA_PRIVADA'!B8");assertThat(first(p).status()).isEqualTo(Status.READY);assertThat(p.toString()+p.eligibility().csv()).doesNotContain("FICHA_PRIVADA");
    }}
    @Test void formulaDeOtraFechaYFechaLiteralInvalidaNoUsanLaExcepcion()throws Exception {try(var w=book()){
        w.getSheetAt(0).getRow(1).createCell(4).setCellFormula("A2");byte[] b=fixture.bytes(w);assertThat(first(plan(b,facts(b,catalogs(true),approval()))).status()).isEqualTo(Status.REVIEW_SOURCE);
        w.getSheetAt(0).getRow(1).getCell(4).removeFormula();w.getSheetAt(0).getRow(1).getCell(4).setCellValue("no es fecha");b=fixture.bytes(w);assertThat(first(plan(b,facts(b,catalogs(true),approval()))).status()).isEqualTo(Status.REVIEW_SOURCE);
    }}
    @Test void cambioDeOrigenOCatalogoInvalidaAprobacion()throws Exception {try(var w=book()){
        byte[] b=fixture.bytes(w);var facts=facts(b,catalogs(true),approval());w.getSheetAt(0).getRow(1).getCell(14).setCellValue("Otra Persona");
        var p=plan(fixture.bytes(w),facts);assertThat(first(p).technicalIssues()).contains("APPROVAL_SOURCE_OR_CATALOG_CHANGED");assertThat(first(p).status()).isEqualTo(Status.BLOCKED_TECHNICAL);
        var other=new CatalogSnapshot(hash("changed-catalog"),fixture.now,true,catalogs(true).entries());
        assertThat(first(plan(b,new HistoricalEligibilityInputs(other,facts.approvals(),actor,contract))).status()).isEqualTo(Status.BLOCKED_TECHNICAL);
    }}
    @Test void instantaneaNoActualActorInconsistenteOSinContratoNoAprueban()throws Exception {try(var w=book()){
        byte[] b=fixture.bytes(w);var f=facts(b,catalogs(false),approval());assertThat(first(plan(b,f)).status()).isEqualTo(Status.VALIDATED_PENDING_PERSISTENCE);
        f=facts(b,catalogs(true),approval());assertThat(first(plan(b,new HistoricalEligibilityInputs(f.catalogs(),f.approvals(),hash("other-actor"),contract))).status()).isEqualTo(Status.BLOCKED_TECHNICAL);
        assertThat(first(plan(b,new HistoricalEligibilityInputs(f.catalogs(),f.approvals(),actor,null))).status()).isEqualTo(Status.VALIDATED_PENDING_PERSISTENCE);
    }}
    void addAction(XSSFWorkbook w,String sheetName,String date){var s=w.createSheet(sheetName);var h=s.createRow(4);h.createCell(1).setCellValue("FECHA");h.createCell(2).setCellValue("GESTIONES");var r=s.createRow(5);r.createCell(1).setCellValue(date);r.createCell(2).setCellValue("Gestion sintetica");}
    @Test void huerfanaAisladaNoBloqueaCasoYActuacionVinculados()throws Exception {try(var w=book()){
        addAction(w,"Ficha","2026-11-01");w.getSheetAt(0).getRow(1).createCell(3).setCellFormula("Ficha!C6");addAction(w,"Huerfana","2026-11-02");
        byte[] b=fixture.bytes(w);var p=plan(b,facts(b,catalogs(true),approval()));assertThat(first(p).status()).isEqualTo(Status.READY);assertThat(p.actionPlan().associated()).isEqualTo(1);assertThat(p.actionPlan().pending()).isEqualTo(1);assertThat(p.actionPlan().actions()).allMatch(a->a.demandadoId()==null&&a.scope().equals("CASE"));
        assertThat(p.changes()).anyMatch(c->c.kind()==Kind.ACTUACION&&c.state()==State.READY);assertThat(p.changes()).anyMatch(c->c.kind()==Kind.FICHA&&c.state()==State.REVIEW);
    }}
    @Test void actuacionLocalInvalidaBloqueaSoloSuOrigen()throws Exception {try(var w=book()){
        addAction(w,"Ficha","2026-99-01");w.getSheetAt(0).getRow(1).createCell(3).setCellFormula("Ficha!C6");byte[] b=fixture.bytes(w);
        var p=plan(b,facts(b,catalogs(true),approval()));assertThat(first(p).sourceIssues()).contains("LOCAL_ACTIONS_PENDING_OR_OMITTED");assertThat(first(p).status()).isEqualTo(Status.REVIEW_SOURCE);
    }}
    @Test void repeticionDeterministaConservaRepartoYProcedenciaDeEdictos()throws Exception {try(var w=book()){
        w.getSheetAt(0).getRow(1).getCell(14).setCellValue("Persona Alfa, Persona Beta y Persona Gamma");byte[] b=fixture.bytes(w);var f=facts(b,catalogs(true),approval());var p=plan(b,f);
        assertThat(plan(b,f)).isEqualTo(p);var d=p.distribution().cases().getFirst();
        assertThat(d.components()).anyMatch(a->a.component().equals("edictos")&&a.inferredFromEmpty());
        for(var amount:d.components())assertThat(d.shares().stream().filter(s->s.component().equals(amount.component())).map(s->s.amount()).reduce(java.math.BigDecimal.ZERO,java.math.BigDecimal::add)).isEqualByComparingTo(amount.normalized());
    }}
    @Test void sucursalSoloPropuestaSinIdRealDelInventarioNoEsReady()throws Exception {try(var w=book()){
        byte[] b=fixture.bytes(w);var entries=new TreeMap<>(catalogs(true).entries());entries.remove("sucursales");var c=new CatalogSnapshot(hash("no-branch"),fixture.now,true,entries);
        var p=plan(b,facts(b,c,approval()));assertThat(first(p).status()).isNotEqualTo(Status.READY);assertThat(first(p).persistenceIssues()).contains("BRANCH_NOT_IN_DATABASE_SNAPSHOT");
    }}
    @Test void correlativoGeneradoNoInventaIdentidadOriginal()throws Exception {try(var w=book()){
        var r=w.getSheetAt(0).getRow(1);r.getCell(0).setBlank();r.getCell(2).setBlank();byte[] b=fixture.bytes(w);
        var p=plan(b,facts(b,catalogs(true),approval()));assertThat(first(p).sourceIssues()).contains("NO_VERIFIABLE_ORIGINAL_CASE_IDENTITY");assertThat(first(p).status()).isEqualTo(Status.REVIEW_SOURCE);
    }}
    @Test void grupoInexistenteOContradictorioNoEsReady()throws Exception {try(var w=book()){
        byte[] b=fixture.bytes(w);var a=approval();for(boolean none:List.of(false,true)){
            var p=plan(b,facts(b,catalogs(true),new CaseApproval(a.catalogIds(),a.stateId(),a.flags(),none,9999)));assertThat(first(p).status()).isEqualTo(Status.BLOCKED_TECHNICAL);
        }
    }}
    @Test void excepcionDeFechaNoOcultaReferenciaInvalidaDeUltimaGestion()throws Exception {try(var w=book()){
        var h=w.getSheetAt(0).getRow(0);var r=w.getSheetAt(0).getRow(1);h.createCell(19).setCellValue("Fecha de actualizacion");r.createCell(19).setCellFormula("'FICHA_PRIVADA'!B8");r.createCell(3).setCellFormula("SUM(A2)");
        byte[] b=fixture.bytes(w);assertThat(first(plan(b,facts(b,catalogs(true),approval()))).status()).isEqualTo(Status.REVIEW_SOURCE);
    }}
    @Test void nuevaDecisionDePersistenciaCambiaLaHuellaDeContenido()throws Exception {try(var w=book()){
        byte[] b=fixture.bytes(w);var a=approval();var flags=new TreeMap<>(a.flags());flags.put("transaccion",true);
        var p1=plan(b,facts(b,catalogs(true),a));var p2=plan(b,facts(b,catalogs(true),new CaseApproval(a.catalogIds(),a.stateId(),flags,true,null)));
        assertThat(p1.changes().stream().filter(c->c.kind()==Kind.CASO).findFirst().orElseThrow().contentDigest()).isNotEqualTo(p2.changes().stream().filter(c->c.kind()==Kind.CASO).findFirst().orElseThrow().contentDigest());
        assertThat(first(p2).sourceIssues()).contains("transaccion:APPROVAL_CONTRADICTS_INITIAL_VALUE");
    }}
    @Test void existenciaDeGrupoSinInventarioDeVinculacionNoBastaParaReady()throws Exception {try(var w=book()){
        byte[] b=fixture.bytes(w);var entries=new TreeMap<>(catalogs(true).entries());entries.put("grupos",Map.of(107,"GRUPO_SINTETICO"));var c=new CatalogSnapshot(hash("group-db"),fixture.now,true,entries);var a=approval();
        var p=plan(b,facts(b,c,new CaseApproval(a.catalogIds(),a.stateId(),a.flags(),false,107)));assertThat(first(p).status()).isEqualTo(Status.VALIDATED_PENDING_PERSISTENCE);assertThat(first(p).persistenceIssues()).contains("GROUP_OWNERSHIP_INVENTORY_REQUIRED");
    }}
}
