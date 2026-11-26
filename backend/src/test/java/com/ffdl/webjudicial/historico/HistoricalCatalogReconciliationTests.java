package com.ffdl.webjudicial.historico;

import java.time.Instant;
import java.util.*;
import org.junit.jupiter.api.Test;
import org.apache.poi.ss.usermodel.CellType;
import com.ffdl.webjudicial.historico.service.HistoricalCatalogReconciler;
import com.ffdl.webjudicial.historico.service.HistoricalCatalogReconciler.Category;
import com.ffdl.webjudicial.historico.dto.HistoricalEligibilityInputs.CatalogSnapshot;
import com.ffdl.webjudicial.historico.dto.HistoricalEligibilityReport.CatalogDecision;
import static com.ffdl.webjudicial.historico.dto.HistoricalPlanningInputs.hash;
import static org.assertj.core.api.Assertions.*;

class HistoricalCatalogReconciliationTests {
    final HistoricalCatalogReconciler service=new HistoricalCatalogReconciler();final String source=hash("synthetic-source");
    CatalogSnapshot db(boolean current,Map<Integer,String> rows){return new CatalogSnapshot(hash("synthetic-db"),Instant.parse("2026-11-19T00:00:00Z"),current,Map.of("juzgados",rows,"estados",Map.of(1,"En proceso",2,"Finalizado",3,"Suspendido",4,"Reabierto")));}
    @Test void coincidenciaUnicaEsReutilizableSinAprobacionAutomatica(){var r=service.reconcile(source,"juzgados","Juzgado sintetico",CellType.STRING,true,db(true,Map.of(10,"Juzgado sintetico")),null);assertThat(r.category()).isEqualTo(Category.B_EXISTING_REUSABLE);assertThat(r.databaseCandidates()).containsExactly(10);assertThat(r.confirmedId()).isNull();}
    @Test void soloAprobacionVerificadaYVinculadaProduceCorrespondenciaConfirmada(){var d=new CatalogDecision("juzgados",hash(source+"\0juzgados\0Juzgado sintetico"),"VERIFIED_APPROVED_MAPPING",10,List.of(10));assertThat(service.reconcile(source,"juzgados","Juzgado sintetico",CellType.STRING,true,db(true,Map.of(10,"Juzgado sintetico")),d).category()).isEqualTo(Category.A_CONFIRMED);}
    @Test void idsInventadosOCambioDeOrigenNoSeConfirman(){for(var d:List.of(new CatalogDecision("juzgados",hash("another-source"),"VERIFIED_APPROVED_MAPPING",10,List.of(10)),new CatalogDecision("juzgados",hash(source+"\0juzgados\0Juzgado sintetico"),"VERIFIED_APPROVED_MAPPING",999,List.of()))){assertThat(service.reconcile(source,"juzgados","Juzgado sintetico",CellType.STRING,true,db(true,Map.of(10,"Juzgado sintetico")),d).category()).isEqualTo(Category.D_ABSENT_OR_AMBIGUOUS);}}
    @Test void catalogoVacioProducePropuestaSinId(){var r=service.reconcile(source,"juzgados","Juzgado sintetico",CellType.STRING,true,db(true,Map.of()),null);assertThat(r.category()).isEqualTo(Category.C_NEW_CANDIDATE);assertThat(r.databaseCandidates()).isEmpty();assertThat(r.confirmedId()).isNull();}
    @Test void variantesLexicasCompartenGrupoSinCrearRegistros(){var db=db(true,Map.of());var a=service.reconcile(source,"juzgados","Juzgado Sintético",CellType.STRING,true,db,null);var b=service.reconcile(source,"juzgados"," JUZGADO sintetico ",CellType.STRING,true,db,null);assertThat(a.canonicalDigest()).isEqualTo(b.canonicalDigest());assertThat(a.category()).isEqualTo(Category.C_NEW_CANDIDATE);}
    @Test void duplicadosNormalizadosEnDestinoSonAmbiguos(){var r=service.reconcile(source,"juzgados","Juzgado sintetico",CellType.STRING,true,db(true,Map.of(10,"Juzgado sintetico",11,"JUZGADO SINTETICO")),null);assertThat(r.category()).isEqualTo(Category.D_ABSENT_OR_AMBIGUOUS);assertThat(r.databaseCandidates()).containsExactly(10,11);}
    @Test void formulaNoSeEvaluaNiSeConvierteEnNombre(){assertThat(service.reconcile(source,"juzgados","Hoja!E3",CellType.FORMULA,true,db(true,Map.of()),null).category()).isEqualTo(Category.D_ABSENT_OR_AMBIGUOUS);}
    @Test void ausenciaOpcionalNoEsAusenciaObligatoria(){assertThat(service.reconcile(source,"juzgados","",CellType.BLANK,true,db(true,Map.of()),null).category()).isEqualTo(Category.E_OPTIONAL_NULL);assertThat(service.reconcile(source,"juzgados","",CellType.BLANK,false,db(true,Map.of()),null).category()).isEqualTo(Category.D_ABSENT_OR_AMBIGUOUS);}
    @Test void marcadorDesconocidoNoSeDescartaComoNull(){assertThat(service.reconcile(source,"juzgados","?",CellType.STRING,true,db(true,Map.of()),null).category()).isEqualTo(Category.D_ABSENT_OR_AMBIGUOUS);}
    @Test void instantaneaAntiguaNoConfirmaCorrespondencias(){assertThat(service.reconcile(source,"juzgados","Juzgado sintetico",CellType.STRING,true,db(false,Map.of(10,"Juzgado sintetico")),null).category()).isEqualTo(Category.D_ABSENT_OR_AMBIGUOUS);}
    @Test void estadoAusenteNoSeleccionaElPrimerEstadoNiFalse(){var r=service.reconcile(source,"estados","",CellType.BLANK,true,db(true,Map.of()),null);assertThat(r.category()).isEqualTo(Category.E_OPTIONAL_NULL);assertThat(r.confirmedId()).isNull();assertThat(r.cause()).contains("APPROVAL_POLICY_STILL_REQUIRED");}
    @Test void noTruncaTextosParaForzarUnCatalogo(){assertThat(service.reconcile(source,"juzgados","A".repeat(151),CellType.STRING,true,db(true,Map.of()),null).cause()).isEqualTo("SOURCE_EXCEEDS_CATALOG_LENGTH_NO_TRUNCATION");}
}
