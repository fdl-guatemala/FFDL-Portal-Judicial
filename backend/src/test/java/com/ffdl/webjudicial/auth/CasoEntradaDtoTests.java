package com.ffdl.webjudicial.auth;

import org.junit.jupiter.api.Test;
import com.ffdl.webjudicial.casos.dto.CasoActualizacionDto;
import tools.jackson.databind.json.JsonMapper;
import static org.assertj.core.api.Assertions.*;

class CasoEntradaDtoTests {
    final JsonMapper json=JsonMapper.builder().build();
    @Test void distinguePropiedadesOmitidasDeNullExplicito(){var omitted=json.readValue("{}",CasoActualizacionDto.class);var explicit=json.readValue("{\"cancelado\":null,\"transaccion\":false,\"estadoId\":null}",CasoActualizacionDto.class);assertThat(omitted.presentes()).isEmpty();assertThat(explicit.presentes()).containsExactlyInAnyOrder("cancelado","transaccion","estadoId");assertThat(explicit.valores().cancelado()).isNull();assertThat(explicit.valores().transaccion()).isFalse();}
    @Test void clienteNoInventaMetadatosDePresencia(){var value=json.readValue("{\"presentes\":[\"cancelado\"],\"valores\":{\"cancelado\":false}}",CasoActualizacionDto.class);assertThat(value.presentes()).isEmpty();assertThat(value.valores().cancelado()).isNull();}
    @Test void conservaValidacionDeTipos(){assertThatThrownBy(()->json.readValue("{\"cancelado\":\"no-es-booleano\"}",CasoActualizacionDto.class)).isInstanceOf(tools.jackson.core.JacksonException.class);}
}
