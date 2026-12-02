package com.ffdl.webjudicial.legacy;

import static org.assertj.core.api.Assertions.*;
import com.ffdl.webjudicial.demandados.dto.DemandadoDto;
import com.ffdl.webjudicial.casos.dto.DemandadoRegistroDto;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

class LegacyProcedenciaContratoTests {
    final JsonMapper json=JsonMapper.builder().build();
    static final String TOKEN="00000000-0000-4000-8000-000000000001";

    @Test void sugerenciaNoExigeCorregirCerosNoSignificativosNiRedondeaDecimalesReales() {
        var mapping=com.ffdl.webjudicial.demandados.service.CalculoFinanciero.asignarCartera(
                new java.math.BigDecimal("10.0000"),new java.math.BigDecimal("20.1000"),
                new java.math.BigDecimal("30.9000"),new java.math.BigDecimal("0.0010"));
        var dto=com.ffdl.webjudicial.legacy.dto.LegacyCartera.ImportesSugeridos.de(mapping);
        assertThat(dto.capital()).isEqualTo("10");
        assertThat(dto.gastosAdministrativos()).isEqualTo("51");
        assertThat(dto.mora()).isEqualTo("0.001");
        assertThat(dto.toString()).doesNotContain("0.001");
    }

    @Test void referenciaSeAdmiteEnEntradaPeroNoSeDevuelveNiApareceEnDiagnosticos() {
        var dto=json.readValue("{\"casoId\":1,\"nombre\":\"Corregido\",\"procedenciaCartera\":\""+TOKEN+"\"}",DemandadoDto.class);
        assertThat(dto.procedenciaCartera()).isEqualTo(TOKEN);
        assertThat(json.writeValueAsString(dto)).doesNotContain("procedenciaCartera",TOKEN);
        assertThat(dto.toString()).doesNotContain(TOKEN,"Corregido");
    }

    @Test void registroCompletoPropagaReferenciaYLosClientesManualesSiguenSiendoCompatibles() {
        var dto=json.readValue("{\"nombre\":\"Corregido\",\"procedenciaCartera\":\""+TOKEN+"\"}",DemandadoRegistroDto.class);
        assertThat(dto.paraCaso(7).procedenciaCartera()).isEqualTo(TOKEN);
        assertThat(dto.paraCaso(7).casoId()).isEqualTo(7);
        assertThat(json.readValue("{\"casoId\":1,\"nombre\":\"Manual\"}",DemandadoDto.class).procedenciaCartera()).isNull();
    }
}
