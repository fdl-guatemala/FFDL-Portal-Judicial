package com.ffdl.webjudicial.historico;

import java.time.Instant;
import java.util.*;
import org.junit.jupiter.api.Test;
import com.ffdl.webjudicial.historico.dto.HistoricalReport.Location;
import com.ffdl.webjudicial.historico.dto.HistoricalPlanningInputs.*;
import com.ffdl.webjudicial.historico.service.CorrelativoProposalPlanner;
import com.ffdl.webjudicial.historico.service.CorrelativoProposalPlanner.Candidate;
import static com.ffdl.webjudicial.historico.dto.HistoricalPlanningInputs.*;
import static org.assertj.core.api.Assertions.*;

class CorrelativoProposalTests {
    final String a=hash("A"),b=hash("B");
    Candidate c(String id,String branch,Integer n){return new Candidate(hash(id),new Location(1,2),1,branch,n,hash("original"+n),"MISSING_CORRELATIVE");}
    Inventory inventory(Map<String,List<Range>> ranges){return new Inventory(hash("inventario"),Instant.parse("2026-11-17T00:00:00Z"),ranges);}
    @Test void reservaTodosLosHistoricosAntesDeProponerYEsDeterminista() {
        var input=List.of(c("vacio1",a,null),c("historico7",a,7),c("vacio2",a,null),c("historico2",a,2));
        var inventory=inventory(Map.of(a,List.of(new Range(1,1),new Range(3,3))));
        var planner=new CorrelativoProposalPlanner();var result=planner.plan(input,inventory);
        assertThat(result).filteredOn(n->n.state().equals("PROPOSED")).extracting("proposed").containsExactlyInAnyOrder(4,5);
        assertThat(result).filteredOn(n->n.state().equals("PRESERVED")).hasSize(2);
        var reversed=new ArrayList<>(input);Collections.reverse(reversed);assertThat(planner.plan(reversed,inventory)).isEqualTo(result);
    }
    @Test void separaSucursalesYBloqueaTodosLosDuplicadosDelMismoAmbito() {
        var planner=new CorrelativoProposalPlanner();
        var result=planner.plan(List.of(c("a1",a,1),c("a2",a,1),c("b1",b,1),c("nuevoA",a,null),c("nuevoB",b,null)),null);
        assertThat(result).filteredOn(n->n.state().equals("CONFLICT")).hasSize(2);
        assertThat(result).filteredOn(n->n.state().equals("PRESERVED")).hasSize(1);
        assertThat(result).filteredOn(n->n.state().equals("PROPOSED")).extracting("proposed").containsExactly(2,2);
        assertThat(result).allSatisfy(n->assertThat(n.inventoryCovered()).isFalse());
    }
    @Test void inventarioExistenteImpideReutilizarYNoRenumerarConflicto() {
        var result=new CorrelativoProposalPlanner().plan(List.of(c("existente",a,7),c("nuevo",a,null)),inventory(Map.of(a,List.of(new Range(1,7)))));
        assertThat(result).filteredOn(n->n.state().equals("CONFLICT")).singleElement().satisfies(n->assertThat(n.proposed()).isNull());
        assertThat(result).filteredOn(n->n.state().equals("PROPOSED")).extracting("proposed").containsExactly(8);
    }
    @Test void ausenciaDeSucursalYAgotamientoNoGeneranNumerosInvalidos() {
        var planner=new CorrelativoProposalPlanner();
        var result=planner.plan(List.of(c("sinSucursal",null,null),c("agotado",a,null)),inventory(Map.of(a,List.of(new Range(1,Integer.MAX_VALUE)))));
        assertThat(result).extracting("cause").contains("BRANCH_UNRESOLVED","NUMBER_RANGE_EXHAUSTED");
        assertThat(result).allSatisfy(n->assertThat(n.proposed()).isNull());
        assertThat(planner.plan(List.of(c("max",a,Integer.MAX_VALUE)),null).getFirst().state()).isEqualTo("PRESERVED");
    }
    @Test void sinInventarioSoloGarantizaLoteYCompletaHuecosNoMaxMasUno() {
        var result=new CorrelativoProposalPlanner().plan(List.of(c("historico",a,7),c("hueco",a,null)),null);
        assertThat(result).filteredOn(n->n.state().equals("PROPOSED")).singleElement().satisfies(n->{assertThat(n.proposed()).isEqualTo(1);assertThat(n.inventoryCovered()).isFalse();});
        // La continuidad definitiva 8 no se implementa aquí.
    }
    @Test void validaOrigenInventarioCatalogoYDefensasDeEntradas() {
        assertThatThrownBy(()->new Range(0,1)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(()->new BranchCatalog(Map.of("A",a,"a",b))).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(()->new Inventory("incorrecto",Instant.EPOCH,Map.of())).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(()->new CorrelativoProposalPlanner().plan(List.of(c("duplicado",a,1),c("duplicado",a,2)),null)).isInstanceOf(IllegalArgumentException.class);
    }
}
