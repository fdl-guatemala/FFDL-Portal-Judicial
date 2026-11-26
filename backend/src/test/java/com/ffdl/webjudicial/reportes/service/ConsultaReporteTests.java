package com.ffdl.webjudicial.reportes.service;

import java.math.BigDecimal;
import java.time.LocalDate;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.databind.json.JsonMapper;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ConsultaReporteTests {
    private final JsonMapper json = JsonMapper.builder().build();

    @Test
    void conservaSeleccionYValidaTipos() {
        var consulta = ConsultaReporte.validarIndependiente(json.readTree("""
                {"entidad":"expedientes","columnas":["correlativo","sucursal"],
                 "filtros":[{"campo":"fechaTrasladoJuridico","operador":"gte","valor":"2026-01-31"},
                            {"campo":"transaccion","operador":"eq","valor":false}],
                 "orden":[{"campo":"sucursal","direccion":"desc"}],"tamano":100}
                """));
        assertThat(consulta.columnas()).extracting(CatalogoReportes.Campo::clave)
                .containsExactly("correlativo", "sucursal");
        assertThat(consulta.filtros()).extracting(ConsultaReporte.Filtro::valor)
                .containsExactly(LocalDate.of(2026, 1, 31), false);
        assertThat(consulta.orden().getFirst().descendente()).isTrue();
        assertThat(consulta.pagina()).isZero();
        assertThat(consulta.tamano()).isEqualTo(100);
    }

    @Test
    void validaDecimalYUsaPaginacionPredeterminada() {
        var consulta = ConsultaReporte.validarIndependiente(json.readTree("""
                {"entidad":"demandados","columnas":["nombre"],
                 "filtros":[{"campo":"montoDemanda","operador":"lte","valor":1234.56}]}
                """));
        assertThat(consulta.filtros().getFirst().valor()).isEqualTo(new BigDecimal("1234.56"));
        assertThat(consulta.pagina()).isZero();
        assertThat(consulta.tamano()).isEqualTo(25);
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "\"pagina\":-1", "\"tamano\":101", "\"tamano\":\"25\"", "\"tamano\":null",
            "\"filtros\":[{\"campo\":\"correlativo\",\"operador\":\"eq\",\"valor\":1.5}]",
            "\"filtros\":[{\"campo\":\"transaccion\",\"operador\":\"eq\",\"valor\":\"true\"}]",
            "\"filtros\":[{\"campo\":\"fechaTrasladoJuridico\",\"operador\":\"gte\",\"valor\":\"2026-02-30\"}]",
            "\"filtros\":[{\"campo\":\"correlativo\",\"operador\":\"contiene\",\"valor\":1}]",
            "\"orden\":[{\"campo\":\"correlativo\",\"direccion\":\"desc nulls first\"}]",
            "\"sucursalId\":1"
    })
    void rechazaConfiguracionInvalida(String propiedad) {
        var solicitud = json.readTree("{\"entidad\":\"expedientes\",\"columnas\":[\"correlativo\"]," + propiedad + "}");
        assertThatThrownBy(() -> ConsultaReporte.validarVista(solicitud)).isInstanceOfSatisfying(
                ResponseStatusException.class, error -> assertThat(error.getStatusCode().value()).isEqualTo(400));
    }
}
