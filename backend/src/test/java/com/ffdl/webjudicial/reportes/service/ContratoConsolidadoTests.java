package com.ffdl.webjudicial.reportes.service;

import com.ffdl.webjudicial.reportes.dto.ReporteDto;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.databind.json.JsonMapper;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ContratoConsolidadoTests {
    private final JsonMapper json = JsonMapper.builder().build();

    @Test
    void publicaSoloLasRutasAprobadasYConservaCadaAliasAnterior() {
        var perfiles = CatalogoConsolidado.perfiles();
        assertThat(perfiles).extracting(ReporteDto.PerfilConsolidado::entidad)
                .containsExactly("expedientes", "demandados", "grupos", "actuaciones", "documentos");
        assertThat(perfiles.stream().map(p -> p.rutas().stream().map(ReporteDto.RutaConsolidada::clave).toList()))
                .containsExactly(List.of("grupo"), List.of("expediente", "expediente.grupo"), List.of("expediente"),
                        List.of("expediente", "expediente.grupo", "demandado"),
                        List.of("expediente", "expediente.grupo", "demandado"));
        for (var entidad : CatalogoReportes.ENTIDADES) {
            var perfil = CatalogoConsolidado.perfil(entidad);
            assertThat(perfil.campos()).extracting(CatalogoConsolidado.Campo::clave).doesNotHaveDuplicates();
            assertThat(perfil.campos()).extracting(CatalogoConsolidado.Campo::encabezadoExcel).doesNotHaveDuplicates();
            assertThat(perfil.campos().stream().flatMap(c -> c.alias().stream())).doesNotHaveDuplicates();
            for (var campo : entidad.campos()) assertThat(perfil.resolver(campo.clave())).isNotNull();
            if (entidad.clave().equals("expedientes"))
                assertThat(perfil.campos().stream().filter(c -> c.tipo() == CatalogoReportes.Tipo.DECIMAL))
                        .extracting(CatalogoConsolidado.Campo::clave).containsExactly("expediente.totalACobrar");
            else if (!entidad.clave().equals("demandados"))
                assertThat(perfil.campos()).noneMatch(c -> c.tipo() == CatalogoReportes.Tipo.DECIMAL);
        }
        var documentos = perfiles.getLast();
        assertThat(documentos.rutas().getLast().opcional()).isTrue();
        assertThat(documentos.rutas().getLast().mismoExpediente()).isTrue();
        assertThat(documentos.columnas()).anyMatch(c -> c.clave().equals("demandado.nombre") && c.admiteNulos());
        assertThat(documentos.columnas()).anyMatch(c -> c.clave().equals("documento.nombre") && !c.admiteNulos());
        assertThat(perfiles.get(2).columnas())
                .anyMatch(c -> c.clave().equals("expediente.correlativo") && c.admiteNulos());
        assertThat(perfiles.get(1).columnas().stream().filter(c ->
                c.clave().equals("demandado.totalCobrar") || c.clave().equals("expediente.totalACobrar")))
                .hasSize(2).allMatch(c -> c.admiteNulos() && c.operadores().contains("esNulo"));
    }

    @Test
    void resuelveLosAliasYValidaFiltrosDeNulidadTipados() {
        var solicitud = json.readTree("""
                {"modo":"consolidada","entidad":"expedientes","columnas":["correlativo","codigoGrupo"],
                 "filtros":[{"campo":"codigoGrupo","operador":"esNulo"},
                            {"campo":"grupo.nombre","operador":"noEsNulo","valor":null},
                            {"campo":"expediente.correlativo","operador":"gte","valor":1}],
                 "orden":[{"campo":"grupo.nombre","direccion":"asc"}],"pagina":2}
                """);
        var hoja = (ConsultaReporte.Consolidada) ConsultaReporte.validarVista(solicitud);
        assertThat(hoja.pagina()).isEqualTo(2);
        assertThat(hoja.seleccion().columnas()).extracting(CatalogoConsolidado.Campo::clave)
                .containsExactly("expediente.correlativo", "grupo.codigo");
        assertThat(hoja.seleccion().filtros()).extracting(ConsultaReporte.Filtro::valor)
                .containsExactly(null, null, 1);
        assertThat(hoja.seleccion().orden().getFirst().campo().clave()).isEqualTo("grupo.nombre");
        assertThat(hoja.seleccion().columnas().getLast().dto().operadores())
                .contains("esNulo", "noEsNulo");
        assertThat(hoja.seleccion().columnas().getFirst().dto().operadores())
                .doesNotContain("esNulo", "noEsNulo");
    }

    @Test
    void validaLibrosMixtosConPrincipalesDistintas() {
        var solicitud = json.readTree("""
                {"hojas":[{"entidad":"expedientes","columnas":["correlativo"]},
                          {"modo":"consolidada","entidad":"demandados","columnas":["demandado.capital","grupo.codigo"]}]}
                """);
        var hojas = ConsultaReporte.validarLibro(solicitud);
        assertThat(hojas).hasSize(2);
        assertThat(hojas.getFirst()).isInstanceOf(ConsultaReporte.Independiente.class);
        assertThat(hojas.getLast()).isInstanceOf(ConsultaReporte.Consolidada.class);
        assertThat(hojas).extracting(ConsultaReporte.HojaValidada::modo).containsExactly("independiente", "consolidada");
        var anterior = ConsultaReporte.validarIndependiente(json.readTree("""
                {"entidad":"expedientes","columnas":["correlativo"]}
                """));
        var explicita = ConsultaReporte.validarIndependiente(json.readTree("""
                {"modo":"independiente","entidad":"expedientes","columnas":["correlativo"]}
                """));
        assertThat(explicita).isEqualTo(anterior);
    }

    @ParameterizedTest
    @ValueSource(strings = {
            """
            {"modo":"otro","entidad":"actuaciones","columnas":["autor"]}
            """,
            """
            {"modo":null,"entidad":"actuaciones","columnas":["autor"]}
            """,
            """
            {"modo":"consolidada","entidad":"expedientes","columnas":["demandado.nombre"]}
            """,
            """
            {"modo":"consolidada","entidad":"actuaciones","columnas":["demandado.capital"]}
            """,
            """
            {"modo":"consolidada","entidad":"documentos","columnas":["nombre"],"filtros":[{"campo":"demandado.edictos","operador":"gte","valor":0}]}
            """,
            """
            {"modo":"consolidada","entidad":"documentos","columnas":["nombre"],"orden":[{"campo":"demandado.montoDemanda","direccion":"asc"}]}
            """,
            """
            {"modo":"consolidada","entidad":"documentos","columnas":["actuacion.fecha"]}
            """,
            """
            {"modo":"consolidada","entidad":"documentos","columnas":["documento.ruta"]}
            """,
            """
            {"modo":"consolidada","entidad":"expedientes","columnas":["grupo.codigo","codigoGrupo"]}
            """,
            """
            {"modo":"consolidada","entidad":"grupos","columnas":["codigo"],"orden":[{"campo":"correlativo","direccion":"asc"},{"campo":"expediente.correlativo","direccion":"desc"}]}
            """,
            """
            {"modo":"consolidada","entidad":"actuaciones","columnas":["descripcion"],"orden":[{"campo":"actuacion.descripcion","direccion":"asc"}]}
            """,
            """
            {"modo":"consolidada","entidad":"documentos","columnas":["nombre"],"filtros":[{"campo":"documento.nombre","operador":"esNulo"}]}
            """,
            """
            {"modo":"consolidada","entidad":"actuaciones","columnas":["autor"],"filtros":[{"campo":"demandado.nombre","operador":"noEsNulo","valor":""}]}
            """,
            """
            {"modo":"consolidada","entidad":"actuaciones","columnas":["autor"],"filtros":[{"campo":"demandado.nombre","operador":"eq","valor":null}]}
            """,
            """
            {"modo":"consolidada","entidad":"actuaciones","columnas":["demandado.nombre"],"sql":"select 1"}
            """,
            """
            {"entidad":"actuaciones","columnas":["demandado.nombre"]}
            """,
            """
            {"entidad":"expedientes","columnas":["correlativo"],"filtros":[{"campo":"fechaTrasladoJuridico","operador":"esNulo"}]}
            """
    })
    void rechazaModalidadesCamposYOperadoresNoElegibles(String solicitud) {
        assertThatThrownBy(() -> ConsultaReporte.validarVista(json.readTree(solicitud))).isInstanceOfSatisfying(
                ResponseStatusException.class, e -> assertThat(e.getStatusCode().value()).isEqualTo(400));
    }

    @Test
    void conservaElLimiteDeUnaHojaPorPrincipalInclusoEntreModalidades() {
        var duplicada = json.readTree("""
                {"hojas":[{"entidad":"expedientes","columnas":["correlativo"]},
                          {"modo":"consolidada","entidad":"expedientes","columnas":["grupo.nombre"]}]}
                """);
        assertThatThrownBy(() -> ConsultaReporte.validarLibro(duplicada)).isInstanceOfSatisfying(
                ResponseStatusException.class, e -> assertThat(e.getStatusCode().value()).isEqualTo(400));
    }
}
