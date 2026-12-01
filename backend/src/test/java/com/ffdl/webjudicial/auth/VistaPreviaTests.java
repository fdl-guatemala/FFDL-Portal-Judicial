package com.ffdl.webjudicial.auth;

import com.ffdl.webjudicial.actuaciones.entity.Actuacion;
import com.ffdl.webjudicial.auditoria.service.AuditoriaExportaciones;
import com.ffdl.webjudicial.auth.config.VistaPreviaConfig;
import com.ffdl.webjudicial.auth.dto.VistaPreviaDto;
import com.ffdl.webjudicial.auth.security.AccesoExpedientes;
import com.ffdl.webjudicial.auth.service.*;
import com.ffdl.webjudicial.casos.entity.Caso;
import com.ffdl.webjudicial.casos.repository.CasoRepository;
import com.ffdl.webjudicial.roles.repository.RolRepository;
import com.ffdl.webjudicial.sucursales.entity.Sucursal;
import com.ffdl.webjudicial.sucursales.dto.SucursalDto;
import com.ffdl.webjudicial.sucursales.repository.SucursalRepository;
import com.ffdl.webjudicial.sucursales.service.SucursalService;
import com.ffdl.webjudicial.usuarios.entity.Usuario;
import com.ffdl.webjudicial.usuarios.repository.UsuarioRepository;
import java.time.*;
import java.util.*;
import java.util.concurrent.*;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.DateUtil;
import org.junit.jupiter.api.*;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.web.servlet.*;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.json.JsonMapper;
import static org.assertj.core.api.Assertions.*;
import static org.hamcrest.Matchers.nullValue;
import static org.mockito.Mockito.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/** La conexion la impone IsolatedPostgresInitializer; jamas usa la base real. */
@SpringBootTest(properties = "app.dev.permission-preview.enabled=true")
@AutoConfigureMockMvc
class VistaPreviaTests {
    static final String PASSWORD = "Vista-previa-123!";
    static final String HASH = new BCryptPasswordEncoder().encode(PASSWORD);
    static final Instant NOW = Instant.parse("2026-11-06T12:00:00Z");
    @Autowired MockMvc mvc;
    @Autowired UsuarioRepository usuarios;
    @Autowired RolRepository roles;
    @Autowired SucursalRepository sucursales;
    @Autowired CasoRepository casos;
    @Autowired com.ffdl.webjudicial.demandados.repository.DemandadoRepository demandados;
    @Autowired com.ffdl.webjudicial.actuaciones.repository.ActuacionRepository actuaciones;
    @Autowired com.ffdl.webjudicial.documentos.repository.DocumentoRepository documentos;
    @Autowired SucursalService catalogo;
    @Autowired SesionService sesiones;
    @Autowired AccesoExpedientes acceso;
    @Autowired JdbcTemplate jdbc;
    @Autowired PlatformTransactionManager manager;
    // No se permite dev en las pruebas de integracion: solo se reemplaza el interruptor,
    // cuya validacion de entorno se prueba por separado sin conexion externa.
    @MockitoBean VistaPreviaConfig config;
    @MockitoBean Clock clock;
    @MockitoSpyBean AuditoriaExportaciones auditoriaExportaciones;
    Usuario admin, asistente;
    Sucursal a, b;
    Caso ca, cb;
    com.ffdl.webjudicial.demandados.entity.Demandado da, db;
    com.ffdl.webjudicial.actuaciones.entity.Actuacion aa, ab;
    com.ffdl.webjudicial.documentos.entity.Documento doca, docb;
    MockHttpSession session;
    String revision = "0";
    @BeforeEach void preparar() throws Exception {
        when(config.enabled()).thenReturn(true); when(clock.instant()).thenReturn(NOW);
        assertThat(jdbc.queryForObject("select current_database()", String.class)).isEqualTo("webjudicial_test");
        String code = UUID.randomUUID().toString().substring(0, 7);
        a = sucursales.saveAndFlush(new Sucursal("A"+code, "Sucursal 1"));
        b = sucursales.saveAndFlush(new Sucursal("B"+code, "Sucursal 160"));
        admin = usuarios.saveAndFlush(new Usuario("Admin original", code+"@example.test", HASH, roles.findByNombre("Admin").orElseThrow(), null));
        asistente = usuarios.saveAndFlush(new Usuario("Asistente", "a"+code+"@example.test", HASH, roles.findByNombre("Asistente").orElseThrow(), a));
        ca = casos.saveAndFlush(new Caso(a, 1, LocalDate.of(2026, 1, 1)));
        cb = casos.saveAndFlush(new Caso(b, 1, LocalDate.of(2026, 1, 1)));
        da = demandados.saveAndFlush(new com.ffdl.webjudicial.demandados.entity.Demandado(ca.getId(), "Demandado A"));
        db = demandados.saveAndFlush(new com.ffdl.webjudicial.demandados.entity.Demandado(cb.getId(), "Demandado B"));
        aa = actuaciones.saveAndFlush(new com.ffdl.webjudicial.actuaciones.entity.Actuacion(ca.getId(), da.getId(), LocalDate.of(2026, 1, 1), "Actuacion A", admin.getId()));
        ab = actuaciones.saveAndFlush(new com.ffdl.webjudicial.actuaciones.entity.Actuacion(cb.getId(), db.getId(), LocalDate.of(2026, 1, 1), "Actuacion B", admin.getId()));
        doca = documentos.saveAndFlush(new com.ffdl.webjudicial.documentos.entity.Documento(ca.getId(), da.getId(), "Documento A", "/a", "application/pdf", 1, admin.getId()));
        docb = documentos.saveAndFlush(new com.ffdl.webjudicial.documentos.entity.Documento(cb.getId(), db.getId(), "Documento B", "/b", "application/pdf", 1, admin.getId()));
        session = login(admin);
    }
    @Test
    void paginaExpedientesBuscaEnTodasLasFilasConAlcanceYDesempate() throws Exception {
        var editor = login(asistente);
        var global = session;
        jdbc.update("update casos set no_expediente='Búsqueda 10', estado_id=null where id=?", ca.getId());
        jdbc.update("update casos set no_expediente='Búsqueda 2', estado_id=null where id=?", cb.getId());
        jdbc.update("update demandados set nombre='Ana AT61 literal_100%' where id=?", da.getId());
        mvc.perform(get("/api/casos/pagina").session(global).param("q", "búsqueda").param("estado", "unknown")
                        .param("orden", "noExpediente").param("tamano", "1"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.total").value(2))
                .andExpect(jsonPath("$.filas[0].caso.id").value(cb.getId()))
                .andExpect(jsonPath("$.filas[0].etiquetas.sucursalId").value(b.getNombre()));
        mvc.perform(get("/api/casos/pagina").session(global).param("q", "búsqueda")
                        .param("orden", "noExpediente").param("pagina", "9999").param("tamano", "1"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.pagina").value(2))
                .andExpect(jsonPath("$.filas[0].caso.id").value(ca.getId()));
        mvc.perform(get("/api/casos/pagina").session(editor).param("q", "literal_100%"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.total").value(1))
                .andExpect(jsonPath("$.filas[0].demandados").value("Ana AT61 literal_100%"));
        mvc.perform(get("/api/casos/pagina").session(editor).param("sucursalId", b.getId().toString()))
                .andExpect(status().isOk()).andExpect(jsonPath("$.total").value(0))
                .andExpect(jsonPath("$.hayRegistros").value(true));
        mvc.perform(get("/api/casos/pagina").session(editor).param("orden", "c.id desc"))
                .andExpect(status().isBadRequest());
        mvc.perform(get("/api/casos/pagina").session(editor).param("tamano", "51"))
                .andExpect(status().isBadRequest());
        mvc.perform(get("/api/casos/pagina").session(editor).param("desde", "2026-06-02").param("hasta", "2026-06-01"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void paginaActuacionesMantieneEnlacesHistoricosYOpcionesDentroDeSucursal() throws Exception {
        var editor = login(asistente);
        var fecha = LocalDate.of(2026, 8, 4);
        var primera = actuaciones.saveAndFlush(new Actuacion(ca.getId(), null, fecha, "Gestión AT61", admin.getId()));
        var segunda = actuaciones.saveAndFlush(new Actuacion(ca.getId(), da.getId(), fecha, "Gestión AT61", admin.getId()));
        actuaciones.saveAndFlush(new Actuacion(cb.getId(), db.getId(), fecha, "Gestión AT61", admin.getId()));
        try {
            mvc.perform(get("/api/actuaciones/pagina").session(editor).param("q", "GESTION AT61")
                            .param("desde", fecha.toString()).param("hasta", fecha.toString()).param("tamano", "1"))
                    .andExpect(status().isOk()).andExpect(jsonPath("$.total").value(2))
                    .andExpect(jsonPath("$.filas[0].actuacion.id").value(segunda.getId()))
                    .andExpect(jsonPath("$.filas[0].demandado.id").value(da.getId()));
            mvc.perform(get("/api/actuaciones/pagina").session(editor).param("q", "gestion at61")
                            .param("orden", "fecha-asc").param("tamano", "1"))
                    .andExpect(status().isOk()).andExpect(jsonPath("$.filas[0].actuacion.id").value(primera.getId()));
            mvc.perform(get("/api/actuaciones/pagina").session(editor).param("alcance", "individual")
                            .param("demandadoId", db.getId().toString()))
                    .andExpect(status().isOk()).andExpect(jsonPath("$.total").value(0));
            mvc.perform(get("/api/actuaciones/referencias/expedientes").session(editor)
                            .param("elegida", cb.getId().toString()))
                    .andExpect(status().isOk()).andExpect(jsonPath("$.seleccionada").isEmpty())
                    .andExpect(jsonPath("$.resultados.filas[0].id").value(ca.getId()));
            mvc.perform(get("/api/actuaciones/referencias/demandados").session(editor)
                            .param("q", "ninguna coincidencia").param("elegida", da.getId().toString()))
                    .andExpect(status().isOk()).andExpect(jsonPath("$.resultados.total").value(0))
                    .andExpect(jsonPath("$.seleccionada.id").value(da.getId()));
            mvc.perform(get("/api/actuaciones/referencias/demandados").session(editor)
                            .param("casoId", cb.getId().toString()).param("elegida", db.getId().toString()))
                    .andExpect(status().isOk()).andExpect(jsonPath("$.resultados.total").value(0))
                    .andExpect(jsonPath("$.seleccionada").isEmpty());
        } finally {
            jdbc.update("delete from actuaciones where descripcion = ? and fecha = ? and caso_id in (?, ?)",
                    "Gestión AT61", fecha, ca.getId(), cb.getId());
        }
    }

    @Test
    void lasPaginasRespetanLaSucursalYRevisionDeLaVistaPrevia() throws Exception {
        cambiar("Asistente", a.getId());
        String anterior = revision;
        mvc.perform(get("/api/casos/pagina").session(session).header(VistaPreviaService.REVISION, anterior))
                .andExpect(status().isOk()).andExpect(jsonPath("$.total").value(1))
                .andExpect(jsonPath("$.filas[0].caso.id").value(ca.getId()));
        mvc.perform(get("/api/actuaciones/pagina").session(session).header(VistaPreviaService.REVISION, anterior))
                .andExpect(status().isOk()).andExpect(jsonPath("$.total").value(1))
                .andExpect(jsonPath("$.filas[0].actuacion.id").value(aa.getId()));
        cambiar("Asistente", b.getId());
        mvc.perform(get("/api/casos/pagina").session(session).header(VistaPreviaService.REVISION, anterior))
                .andExpect(status().isConflict());
        mvc.perform(get("/api/actuaciones/pagina").session(session).header(VistaPreviaService.REVISION, revision))
                .andExpect(status().isOk()).andExpect(jsonPath("$.filas[0].actuacion.id").value(ab.getId()));
    }

    @ParameterizedTest
    @ValueSource(strings = {"Admin", "Asistente", "Asesor legal", "Gerente de sucursal",
            "Gerencia general", "Auditoria", "Jefe de operaciones"})
    void reportesRespetanLosSieteRoles(String rol) throws Exception {
        boolean local = Set.of("Asistente", "Asesor legal", "Gerente de sucursal").contains(rol);
        var usuario = usuarios.saveAndFlush(new Usuario("Usuario Reportes", UUID.randomUUID() + "@example.test",
                HASH, roles.findByNombre(rol).orElseThrow(), local ? a : null));
        var sesionReporte = login(usuario);
        String prefijoGrupos = "R52-" + UUID.randomUUID().toString().substring(0, 10);
        int grupoA = crearGrupoReporte(prefijoGrupos + "-A");
        int grupoB = crearGrupoReporte(prefijoGrupos + "-B");
        int grupoLibre = crearGrupoReporte(prefijoGrupos + "-Z");
        jdbc.update("update casos set grupo_id = ? where id = ?", grupoA, ca.getId());
        jdbc.update("update casos set grupo_id = ? where id = ?", grupoB, cb.getId());
        try {
            mvc.perform(get("/api/reportes/catalogo").session(sesionReporte))
                    .andExpect(status().isOk()).andExpect(header().string("Cache-Control", "no-store"))
                    .andExpect(jsonPath("$.entidades.length()").value(5))
                    .andExpect(jsonPath("$.tamanoPredeterminado").value(25))
                    .andExpect(jsonPath("$.tamanoMaximo").value(100))
                    .andExpect(jsonPath("$.limites.filasPorHoja").value(25000))
                    .andExpect(jsonPath("$.limites.exportacionesSimultaneasGlobales").value(1))
                    .andExpect(jsonPath("$.limites.exportacionesSimultaneasPorUsuario").value(1));
            for (String entidad : List.of("expedientes", "demandados", "actuaciones", "documentos")) {
                String body = """
                        {"entidad":"%s","columnas":["sucursal","correlativo"],
                         "filtros":[{"campo":"sucursal","operador":"contiene","valor":"%s"}],
                         "orden":[{"campo":"sucursal","direccion":"asc"}]}
                        """.formatted(entidad, a.getCodigo().substring(1));
                mvc.perform(post("/api/reportes/previsualizar").session(sesionReporte).with(csrf().asHeader())
                                .contentType("application/json").content(body))
                        .andExpect(status().isOk()).andExpect(header().string("Cache-Control", "no-store"))
                        .andExpect(jsonPath("$.filas[0][0]").value(a.getCodigo()))
                        .andExpect(jsonPath("$.total").value(local ? 1 : 2));
                String consolidada = body.replace("{\"entidad\"", "{\"modo\":\"consolidada\",\"entidad\"");
                mvc.perform(reporte(consolidada).session(sesionReporte))
                        .andExpect(status().isOk()).andExpect(header().string("Cache-Control", "no-store"))
                        .andExpect(jsonPath("$.columnas[0].clave").value("expediente.sucursal"))
                        .andExpect(jsonPath("$.filas[0][0]").value(a.getCodigo()))
                        .andExpect(jsonPath("$.total").value(local ? 1 : 2));
            }
            var grupos = mvc.perform(reporte("""
                    {"modo":"consolidada","entidad":"grupos","columnas":["grupo.codigo","expediente.sucursal"],
                     "filtros":[{"campo":"grupo.codigo","operador":"contiene","valor":"%s"}],
                     "orden":[{"campo":"grupo.codigo","direccion":"asc"}]}
                    """.formatted(prefijoGrupos)).session(sesionReporte))
                    .andExpect(status().isOk()).andExpect(jsonPath("$.filas[0][1]").value(a.getCodigo()))
                    .andExpect(jsonPath("$.total").value(local ? 1 : rol.equals("Admin") ? 3 : 2));
            if (rol.equals("Admin")) grupos.andExpect(jsonPath("$.filas[2][1]").value(nullValue()));
        } finally {
            jdbc.update("update casos set grupo_id = null where id in (?, ?)", ca.getId(), cb.getId());
            jdbc.update("delete from grupos where id in (?, ?, ?)", grupoA, grupoB, grupoLibre);
            sesiones.invalidar(sesionReporte);
            usuarios.deleteById(usuario.getId());
        }
    }

    @Test
    void reportesBloqueadosEnSimulacionInclusoComoAdmin() throws Exception {
        cambiar("Admin", null);
        mvc.perform(get("/api/reportes/catalogo").session(session).header(VistaPreviaService.REVISION, revision))
                .andExpect(status().isForbidden()).andExpect(header().string("Cache-Control", "no-store"));
        mvc.perform(post("/api/reportes/previsualizar").session(session).with(csrf().asHeader())
                        .header(VistaPreviaService.REVISION, revision).contentType("application/json")
                        .content("{\"entidad\":\"expedientes\",\"columnas\":[\"correlativo\"]}"))
                .andExpect(status().isForbidden());
        mvc.perform(reporte("""
                {"modo":"consolidada","entidad":"expedientes","columnas":["grupo.codigo"]}
                """).header(VistaPreviaService.REVISION, revision))
                .andExpect(status().isForbidden()).andExpect(header().string("Cache-Control", "no-store"));
    }

    @Test
    void reportesExigenSesionCsrfYRevisionVigente() throws Exception {
        String consolidada = """
                {"modo":"consolidada","entidad":"expedientes","columnas":["grupo.codigo"]}
                """;
        mvc.perform(get("/api/reportes/catalogo")).andExpect(status().isUnauthorized());
        mvc.perform(post("/api/reportes/previsualizar").with(csrf().asHeader())
                        .contentType("application/json").content(consolidada)).andExpect(status().isUnauthorized());
        mvc.perform(post("/api/reportes/previsualizar").session(session).contentType("application/json").content("{}"))
                .andExpect(status().isForbidden());
        mvc.perform(post("/api/reportes/previsualizar").session(session)
                        .contentType("application/json").content(consolidada)).andExpect(status().isForbidden());
        cambiar("Asistente", a.getId());
        mvc.perform(get("/api/reportes/catalogo").session(session).header(VistaPreviaService.REVISION, "0"))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("PREVIEW_CONTEXT_CHANGED"));
        mvc.perform(reporte(consolidada).header(VistaPreviaService.REVISION, "0"))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("PREVIEW_CONTEXT_CHANGED"));
    }

    @Test
    void reportesFiltranPaginanYConservanUnaFilaPorRegistro() throws Exception {
        var otro = demandados.saveAndFlush(new com.ffdl.webjudicial.demandados.entity.Demandado(ca.getId(), "Demandado A2"));
        var invalida = actuaciones.saveAndFlush(new com.ffdl.webjudicial.actuaciones.entity.Actuacion(
                ca.getId(), db.getId(), LocalDate.of(2026, 1, 1), "Asociación ajena", admin.getId()));
        var docInvalido = documentos.saveAndFlush(new com.ffdl.webjudicial.documentos.entity.Documento(
                ca.getId(), db.getId(), "Asociación ajena", "/otro", "application/pdf", 1, admin.getId()));
        try {
            for (String entidad : List.of("expedientes", "actuaciones", "documentos")) {
                var columnas = switch (entidad) {
                    case "actuaciones" -> "\"descripcion\",\"autor\"";
                    case "documentos" -> "\"nombre\",\"subidoEn\"";
                    default -> "\"correlativo\",\"fechaTrasladoJuridico\",\"transaccion\"";
                };
                mvc.perform(reporte("""
                        {"entidad":"%s","columnas":[%s],
                         "filtros":[{"campo":"sucursal","operador":"eq","valor":"%s"}]}
                        """.formatted(entidad, columnas, a.getCodigo())))
                        .andExpect(status().isOk()).andExpect(jsonPath("$.total").value(1));
            }
            String body = """
                    {"entidad":"demandados","columnas":["nombre","montoDemanda","capital"],
                     "filtros":[{"campo":"sucursal","operador":"eq","valor":"%s"},
                                {"campo":"nombre","operador":"contiene","valor":"demandado a"},
                                {"campo":"capital","operador":"gte","valor":0.00}],
                     "orden":[{"campo":"correlativo","direccion":"desc"}],"tamano":1,"pagina":%%d}
                    """.formatted(a.getCodigo());
            mvc.perform(reporte(body.formatted(0))).andExpect(status().isOk())
                    .andExpect(jsonPath("$.total").value(2)).andExpect(jsonPath("$.totalPaginas").value(2))
                    .andExpect(jsonPath("$.filas[0][0]").value("Demandado A"));
            mvc.perform(reporte(body.formatted(1))).andExpect(status().isOk())
                    .andExpect(jsonPath("$.filas[0][0]").value("Demandado A2"));
            mvc.perform(reporte(body.formatted(2))).andExpect(status().isOk())
                    .andExpect(jsonPath("$.filas").isEmpty());
        } finally {
            documentos.deleteById(docInvalido.getId());
            actuaciones.deleteById(invalida.getId());
            demandados.deleteById(otro.getId());
        }
    }

    @Test
    void reportesAplicanVisibilidadDeGrupos() throws Exception {
        String prefijo = UUID.randomUUID().toString().substring(0, 8);
        Integer vinculado = jdbc.queryForObject("insert into grupos(codigo) values (?) returning id",
                Integer.class, prefijo + "-A");
        Integer libre = jdbc.queryForObject("insert into grupos(codigo) values (?) returning id",
                Integer.class, prefijo + "-Z");
        jdbc.update("update casos set grupo_id = ? where id = ?", vinculado, ca.getId());
        var lector = usuarios.saveAndFlush(new Usuario("Lector Reportes", UUID.randomUUID() + "@example.test",
                HASH, roles.findByNombre("Auditoria").orElseThrow(), null));
        var sesionLector = login(lector);
        var sesionLocal = login(asistente);
        String body = """
                {"entidad":"grupos","columnas":["codigo","sucursal"],
                 "filtros":[{"campo":"codigo","operador":"contiene","valor":"%s"}],
                 "orden":[{"campo":"codigo","direccion":"asc"}]}
                """.formatted(prefijo);
        try {
            mvc.perform(reporte(body)).andExpect(status().isOk()).andExpect(jsonPath("$.total").value(2));
            for (var sesionReporte : List.of(sesionLector, sesionLocal)) {
                mvc.perform(reporte(body).session(sesionReporte)).andExpect(status().isOk())
                        .andExpect(jsonPath("$.total").value(1))
                        .andExpect(jsonPath("$.filas[0][0]").value(prefijo + "-A"));
            }
            mvc.perform(reporte("""
                    {"entidad":"expedientes","columnas":["sucursal"],
                     "filtros":[{"campo":"sucursal","operador":"eq","valor":"%s"}]}
                    """.formatted(b.getCodigo())).session(sesionLocal))
                    .andExpect(status().isOk()).andExpect(jsonPath("$.total").value(0));
        } finally {
            sesiones.invalidar(sesionLocal);
            sesiones.invalidar(sesionLector);
            usuarios.deleteById(lector.getId());
            jdbc.update("update casos set grupo_id = null where id = ?", ca.getId());
            jdbc.update("delete from grupos where id in (?, ?)", vinculado, libre);
        }
    }

    @Test
    void reportesRechazanColumnasFiltrosYOrdenesProhibidos() throws Exception {
        for (String body : List.of(
                "{\"entidad\":\"usuarios\",\"columnas\":[\"correo\"]}",
                "{\"entidad\":\"documentos\",\"columnas\":[\"ruta\"]}",
                "{\"entidad\":\"demandados\",\"columnas\":[\"nombre\"],\"filtros\":[{\"campo\":\"referenciaOrigen\",\"operador\":\"eq\",\"valor\":\"x\"}]}",
                "{\"entidad\":\"actuaciones\",\"columnas\":[\"autor\"],\"orden\":[{\"campo\":\"descripcion\",\"direccion\":\"asc\"}]}",
                "{\"entidad\":\"expedientes\",\"columnas\":[\"correlativo\"],\"tamano\":101}",
                "{\"entidad\":\"expedientes\",\"columnas\":[\"correlativo\"],\"sucursalId\":1}")) {
            mvc.perform(reporte(body)).andExpect(status().isBadRequest())
                    .andExpect(header().string("Cache-Control", "no-store"));
        }
    }

    @Test
    void catalogoAditivoYExportacionMixta() throws Exception {
        mvc.perform(get("/api/reportes/catalogo").session(session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.entidades[0].columnas[0].clave").value("sucursal"))
                .andExpect(jsonPath("$.entidades[0].columnas[0].operadores.length()").value(2))
                .andExpect(jsonPath("$.modalidades[0].predeterminada").value(true))
                .andExpect(jsonPath("$.modalidades[1].clave").value("consolidada"))
                .andExpect(jsonPath("$.modalidades[1].ejecutable").value(true))
                .andExpect(jsonPath("$.modalidades[1].exportable").value(true))
                .andExpect(jsonPath("$.consolidados[0].rutas[0].clave").value("grupo"))
                .andExpect(jsonPath("$.operadoresNulos[0].etiqueta").value("Está vacío"));
        mvc.perform(reporte("""
                {"modo":"independiente","entidad":"expedientes","columnas":["correlativo"]}
                """)).andExpect(status().isOk()).andExpect(jsonPath("$.columnas[0].clave").value("correlativo"));
        mvc.perform(reporte("""
                {"modo":"consolidada","entidad":"expedientes","columnas":["grupo.nombre"]}
                """)).andExpect(status().isOk()).andExpect(header().string("Cache-Control", "no-store"))
                .andExpect(jsonPath("$.columnas[0].clave").value("grupo.nombre"));
        mvc.perform(reporte("""
                {"entidad":"expedientes","columnas":["grupo.nombre"]}
                """)).andExpect(status().isBadRequest());
        try {
            var bytes = mvc.perform(exportar("""
                    {"hojas":[{"entidad":"expedientes","columnas":["correlativo"]},
                              {"modo":"consolidada","entidad":"demandados","columnas":["expediente.correlativo"]}]}
                    """)).andExpect(status().isOk()).andReturn().getResponse().getContentAsByteArray();
            try (var libro = abrirExcel(bytes)) {
                assertThat(libro.getNumberOfSheets()).isEqualTo(2);
                assertThat(libro.getSheetName(0)).isEqualTo("Expedientes");
                assertThat(libro.getSheetName(1)).isEqualTo("Demandados");
                assertThat(libro.getSheetAt(0).getRow(0).getCell(0).getStringCellValue()).isEqualTo("Correlativo");
                assertThat(libro.getSheetAt(1).getRow(0).getCell(0).getStringCellValue())
                        .isEqualTo("Expediente · Correlativo");
            }
            mvc.perform(get("/api/auditoria/exportaciones").session(session)).andExpect(status().isOk())
                    .andExpect(jsonPath("$[0].hojas[0].modo").value("independiente"))
                    .andExpect(jsonPath("$[0].hojas[1].modo").value("consolidada"))
                    .andExpect(jsonPath("$[0].hojas[1].entidadesRelacionadas[0]").value("expedientes"));
        } finally {
            jdbc.update("delete from auditoria_exportaciones_reportes where actor_id = ?", admin.getId());
        }
    }

    @Test
    void postgresqlImpideVincularUnGrupoADosCasosInclusoEnSucursalesDistintas() {
        var definicion = jdbc.queryForObject("""
                select pg_get_constraintdef(c.oid)
                from pg_constraint c
                join pg_index i on i.indexrelid = c.conindid
                where c.conrelid = 'public.casos'::regclass and c.conname = 'uq_casos_grupo'
                  and c.contype = 'u' and c.convalidated
                  and i.indisunique and i.indisvalid and i.indisready
                """, String.class);
        assertThat(definicion).isEqualTo("UNIQUE (grupo_id)");
        var transaccion = new TransactionTemplate(manager);
        assertThatThrownBy(() -> transaccion.executeWithoutResult(estado -> {
            Integer grupo = jdbc.queryForObject("insert into grupos(codigo) values (?) returning id",
                    Integer.class, "R51-" + UUID.randomUUID().toString().substring(0, 12));
            assertThat(jdbc.update("update casos set grupo_id = ? where id = ?", grupo, ca.getId())).isEqualTo(1);
            jdbc.update("update casos set grupo_id = ? where id = ?", grupo, cb.getId());
        })).isInstanceOfSatisfying(org.springframework.dao.DuplicateKeyException.class, error -> {
            assertThat(error.getMostSpecificCause()).isInstanceOfSatisfying(
                    org.postgresql.util.PSQLException.class, postgres -> {
                        assertThat(postgres.getSQLState()).isEqualTo("23505");
                        assertThat(postgres.getServerErrorMessage().getConstraint()).isEqualTo("uq_casos_grupo");
                    });
        });
        assertThat(jdbc.queryForObject("select count(*) from casos where id in (?, ?) and grupo_id is null",
                Long.class, ca.getId(), cb.getId())).isEqualTo(2);
    }

    @Test
    void consolidadasConservanFilasPrincipalesYUsanRelacionesReales() throws Exception {
        String codigoGrupo = "R52-'" + UUID.randomUUID().toString().substring(0, 10);
        int grupo = crearGrupoReporte(codigoGrupo);
        jdbc.update("update casos set grupo_id = ?, juzgado = ? where id = ?", grupo, "Juzgado A", ca.getId());
        var otro = demandados.saveAndFlush(new com.ffdl.webjudicial.demandados.entity.Demandado(
                ca.getId(), "Demandado A2"));
        jdbc.update("update demandados set capital = 24 where id = ?", otro.getId());
        var accionSinDemandado = actuaciones.saveAndFlush(new com.ffdl.webjudicial.actuaciones.entity.Actuacion(
                ca.getId(), null, LocalDate.of(2026, 1, 2), "Acción general", admin.getId()));
        var accionCruzada = actuaciones.saveAndFlush(new com.ffdl.webjudicial.actuaciones.entity.Actuacion(
                ca.getId(), db.getId(), LocalDate.of(2026, 1, 2), "Acción ajena", admin.getId()));
        var docAdicional = documentos.saveAndFlush(new com.ffdl.webjudicial.documentos.entity.Documento(
                ca.getId(), da.getId(), "Documento A2", "/a2", "application/pdf", 1, admin.getId()));
        var docSinDemandado = documentos.saveAndFlush(new com.ffdl.webjudicial.documentos.entity.Documento(
                ca.getId(), null, "Documento general", "/general", "application/pdf", 1, admin.getId()));
        var docCruzado = documentos.saveAndFlush(new com.ffdl.webjudicial.documentos.entity.Documento(
                ca.getId(), db.getId(), "Documento ajeno", "/ajeno", "application/pdf", 1, admin.getId()));
        String sucursales = """
                ,"filtros":[{"campo":"expediente.sucursal","operador":"contiene","valor":"%s"}]
                """.formatted(a.getCodigo().substring(1));
        try {
            vistaConsolidada("expedientes", "\"expediente.sucursal\",\"correlativo\",\"grupo.codigo\"",
                    sucursales + ",\"orden\":[{\"campo\":\"expediente.sucursal\",\"direccion\":\"asc\"}]")
                    .andExpect(jsonPath("$.total").value(2))
                    .andExpect(jsonPath("$.filas[0][0]").value(a.getCodigo()))
                    .andExpect(jsonPath("$.filas[0][1]").value(1))
                    .andExpect(jsonPath("$.filas[0][2]").value(codigoGrupo))
                    .andExpect(jsonPath("$.filas[1][0]").value(b.getCodigo()))
                    .andExpect(jsonPath("$.filas[1][1]").value(1))
                    .andExpect(jsonPath("$.filas[1][2]").value(nullValue()));

            vistaConsolidada("demandados", "\"demandado.nombre\",\"demandado.capital\",\"expediente.juzgado\",\"grupo.codigo\"",
                    sucursales)
                    .andExpect(jsonPath("$.total").value(3))
                    .andExpect(jsonPath("$.filas[0][0]").value("Demandado A"))
                    .andExpect(jsonPath("$.filas[0][2]").value("Juzgado A"))
                    .andExpect(jsonPath("$.filas[0][3]").value(codigoGrupo))
                    .andExpect(jsonPath("$.filas[1][0]").value("Demandado B"))
                    .andExpect(jsonPath("$.filas[1][2]").value(nullValue()))
                    .andExpect(jsonPath("$.filas[2][0]").value("Demandado A2"))
                    .andExpect(jsonPath("$.filas[2][1]").value(24));

            vistaConsolidada("demandados", "\"demandado.nombre\"", """
                    ,"filtros":[{"campo":"demandado.capital","operador":"gte","valor":24.00},
                                {"campo":"expediente.fechaTrasladoJuridico","operador":"lte","valor":"2026-01-01"},
                                {"campo":"grupo.codigo","operador":"eq","valor":"%s"}]
                    """.formatted(codigoGrupo))
                    .andExpect(jsonPath("$.total").value(1))
                    .andExpect(jsonPath("$.filas[0][0]").value("Demandado A2"));

            vistaConsolidada("grupos", "\"grupo.codigo\",\"expediente.juzgado\"",
                    ",\"filtros\":[{\"campo\":\"grupo.codigo\",\"operador\":\"eq\",\"valor\":\"" + codigoGrupo + "\"}]")
                    .andExpect(jsonPath("$.total").value(1))
                    .andExpect(jsonPath("$.filas[0][1]").value("Juzgado A"));

            vistaConsolidada("actuaciones", "\"actuacion.descripcion\",\"expediente.sucursal\",\"grupo.codigo\",\"demandado.nombre\"",
                    sucursales)
                    .andExpect(jsonPath("$.total").value(3))
                    .andExpect(jsonPath("$.filas[0][1]").value(a.getCodigo()))
                    .andExpect(jsonPath("$.filas[0][2]").value(codigoGrupo))
                    .andExpect(jsonPath("$.filas[0][3]").value("Demandado A"))
                    .andExpect(jsonPath("$.filas[1][1]").value(b.getCodigo()))
                    .andExpect(jsonPath("$.filas[1][3]").value("Demandado B"))
                    .andExpect(jsonPath("$.filas[2][0]").value("Acción general"))
                    .andExpect(jsonPath("$.filas[2][3]").value(nullValue()));

            vistaConsolidada("documentos", "\"documento.nombre\",\"expediente.juzgado\",\"grupo.codigo\",\"demandado.nombre\"",
                    sucursales)
                    .andExpect(jsonPath("$.total").value(4))
                    .andExpect(jsonPath("$.filas[0][1]").value("Juzgado A"))
                    .andExpect(jsonPath("$.filas[0][2]").value(codigoGrupo))
                    .andExpect(jsonPath("$.filas[0][3]").value("Demandado A"))
                    .andExpect(jsonPath("$.filas[1][3]").value("Demandado B"))
                    .andExpect(jsonPath("$.filas[3][3]").value(nullValue()));

            String criterios = """
                    ,"filtros":[{"campo":"grupo.codigo","operador":"eq","valor":"%s"},
                                {"campo":"expediente.juzgado","operador":"contiene","valor":"JUZGADO A"}],
                     "orden":[{"campo":"demandado.nombre","direccion":"desc"}],"tamano":1
                    """.formatted(codigoGrupo);
            var nombres = List.of("Documento A", "Documento A2", "Documento general");
            for (int pagina = 0; pagina < nombres.size(); pagina++) {
                vistaConsolidada("documentos", "\"documento.nombre\"", criterios + ",\"pagina\":" + pagina)
                        .andExpect(jsonPath("$.total").value(3)).andExpect(jsonPath("$.totalPaginas").value(3))
                        .andExpect(jsonPath("$.filas.length()").value(1))
                        .andExpect(jsonPath("$.filas[0][0]").value(nombres.get(pagina)));
            }
            vistaConsolidada("documentos", "\"documento.nombre\"", criterios + ",\"pagina\":3")
                    .andExpect(jsonPath("$.total").value(3)).andExpect(jsonPath("$.filas").isEmpty());

            for (String operador : List.of("esNulo", "noEsNulo")) {
                String filtros = """
                        ,"filtros":[{"campo":"grupo.codigo","operador":"eq","valor":"%s"},
                                    {"campo":"demandado.nombre","operador":"%s"}]
                        """.formatted(codigoGrupo, operador);
                boolean esNulo = operador.equals("esNulo");
                vistaConsolidada("documentos", "\"documento.nombre\"", filtros)
                        .andExpect(jsonPath("$.total").value(esNulo ? 1 : 2))
                        .andExpect(jsonPath("$.filas[0][0]").value(esNulo ? "Documento general" : "Documento A"));
            }
            jdbc.update("update grupos set nombre = '=1+1' where id = ?", grupo);
            verificarLibroConsolidado(sucursales, codigoGrupo);
        } finally {
            jdbc.update("delete from auditoria_exportaciones_reportes where actor_id = ?", admin.getId());
            actuaciones.deleteAllById(List.of(accionSinDemandado.getId(), accionCruzada.getId()));
            documentos.deleteAllById(List.of(docAdicional.getId(), docSinDemandado.getId(), docCruzado.getId()));
            demandados.deleteById(otro.getId());
            jdbc.update("update casos set grupo_id = null, juzgado = null where id = ?", ca.getId());
            jdbc.update("delete from grupos where id = ?", grupo);
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"", ", correlativo integer, constraint uq_casos_grupo unique (correlativo)"})
    void bloqueaGrupoSinUnicidadComprobable(String columnasAdicionales) {
        var transaccion = new TransactionTemplate(manager);
        transaccion.setIsolationLevel(org.springframework.transaction.TransactionDefinition.ISOLATION_REPEATABLE_READ);
        var respuesta = transaccion.execute(estado -> {
            estado.setRollbackOnly();
            jdbc.execute("create temporary table casos (grupo_id integer" + columnasAdicionales + ") on commit drop");
            try {
                var vista = mvc.perform(reporte("""
                        {"modo":"consolidada","entidad":"grupos","columnas":["expediente.correlativo"]}
                        """)).andReturn().getResponse();
                mvc.perform(exportar("""
                        {"hojas":[{"entidad":"demandados","columnas":["nombre"]},
                                  {"modo":"consolidada","entidad":"grupos","columnas":["expediente.correlativo"]}]}
                        """)).andExpect(status().isServiceUnavailable())
                        .andExpect(header().doesNotExist("Content-Disposition")).andExpect(content().bytes(new byte[0]));
                return vista;
            } catch (Exception error) {
                throw new AssertionError(error);
            }
        });
        assertThat(respuesta.getStatus()).isEqualTo(503);
        assertThat(respuesta.getHeader("Cache-Control")).isEqualTo("no-store");
    }

    @Test
    void consolidadaRechazaCamposInternosManipulacionDelAlcanceYSql() throws Exception {
        for (String extra : List.of(
                "\"sucursalId\":" + b.getId(),
                "\"sql\":\"select 1\"",
                "\"filtros\":[{\"campo\":\"demandado.capital\",\"operador\":\"gte\",\"valor\":0}]",
                "\"orden\":[{\"campo\":\"documento.nombre\",\"direccion\":\"desc nulls first\"}]",
                "\"filtros\":[{\"campo\":\"documento.ruta\",\"operador\":\"eq\",\"valor\":\"ruta\"}]")) {
            mvc.perform(reporte("""
                    {"modo":"consolidada","entidad":"documentos","columnas":["documento.nombre"],%s}
                    """.formatted(extra)))
                    .andExpect(status().isBadRequest()).andExpect(header().string("Cache-Control", "no-store"));
        }
    }

    private void verificarLibroConsolidado(String sucursales, String codigoGrupo) throws Exception {
        jdbc.update("update documentos set subido_en = timestamp '2026-01-01 12:30:00' where caso_id = ?", ca.getId());
        String filtroGrupo = """
                ,"filtros":[{"campo":"grupo.codigo","operador":"eq","valor":"%s"}]
                """.formatted(codigoGrupo);
        var hojas = List.of(
                solicitudConsolidada("documentos", "\"documento.nombre\",\"demandado.nombre\",\"documento.subidoEn\"",
                        filtroGrupo + """
                                ,"orden":[{"campo":"demandado.nombre","direccion":"desc"},
                                          {"campo":"expediente.correlativo","direccion":"asc"}]
                                """),
                solicitudConsolidada("demandados", "\"demandado.capital\",\"demandado.nombre\",\"expediente.juzgado\"",
                        sucursales),
                solicitudConsolidada("grupos", "\"grupo.nombre\",\"expediente.correlativo\"", filtroGrupo),
                solicitudConsolidada("actuaciones", "\"actuacion.fecha\",\"demandado.nombre\",\"grupo.codigo\"",
                        sucursales),
                solicitudConsolidada("expedientes", "\"grupo.nombre\",\"expediente.demandaPresentada\",\"correlativo\"",
                        sucursales));
        var nombres = List.of("Documentos", "Demandados", "Grupos", "Actuaciones", "Expedientes");
        var encabezados = List.of(
                List.of("Documento · Nombre", "Demandado · Nombre", "Documento · Fecha de carga"),
                List.of("Demandado · Capital", "Demandado · Nombre", "Expediente · Juzgado"),
                List.of("Grupo · Nombre", "Expediente · Correlativo"),
                List.of("Actuación · Fecha", "Demandado · Nombre", "Grupo · Código"),
                List.of("Grupo · Nombre", "Expediente · Demanda presentada", "Expediente · Correlativo"));
        var bytes = mvc.perform(exportar("{\"hojas\":[" + String.join(",", hojas) + "]}"))
                .andExpect(status().isOk()).andExpect(header().string("Cache-Control", "no-store"))
                .andReturn().getResponse().getContentAsByteArray();
        var json = JsonMapper.builder().build();
        try (var libro = abrirExcel(bytes)) {
            assertThat(libro.getNumberOfSheets()).isEqualTo(5);
            for (int i = 0; i < hojas.size(); i++) {
                var respuesta = mvc.perform(reporte(hojas.get(i))).andExpect(status().isOk())
                        .andReturn().getResponse();
                var vista = json.readTree(respuesta.getContentAsByteArray());
                var hoja = libro.getSheetAt(i);
                assertThat(hoja.getSheetName()).isEqualTo(nombres.get(i));
                assertThat(hoja.getLastRowNum()).isEqualTo(vista.get("total").asInt());
                assertThat(hoja.getPaneInformation().isFreezePane()).isTrue();
                assertThat(hoja.getCTWorksheet().getAutoFilter().getRef())
                        .isEqualTo("A1:" + (char) ('A' + encabezados.get(i).size() - 1) + (hoja.getLastRowNum() + 1));
                for (int j = 0; j < encabezados.get(i).size(); j++) {
                    assertThat(hoja.getRow(0).getCell(j).getStringCellValue()).isEqualTo(encabezados.get(i).get(j));
                    var tipo = vista.get("columnas").get(j).get("tipo").asString();
                    for (int k = 0; k < hoja.getLastRowNum(); k++) {
                        var esperado = vista.get("filas").get(k).get(j);
                        var celda = hoja.getRow(k + 1).getCell(j);
                        if (esperado.isNull()) {
                            assertThat(celda.getCellType()).isEqualTo(CellType.BLANK);
                            continue;
                        }
                        switch (tipo) {
                            case "TEXTO" -> {
                                assertThat(celda.getCellType()).isEqualTo(CellType.STRING);
                                assertThat(celda.getStringCellValue()).isEqualTo(esperado.asString());
                            }
                            case "BOOLEANO" -> assertThat(celda.getBooleanCellValue()).isEqualTo(esperado.asBoolean());
                            case "ENTERO", "DECIMAL" -> {
                                assertThat(celda.getNumericCellValue()).isEqualTo(esperado.asDouble());
                                if (tipo.equals("DECIMAL")) assertThat(celda.getCellStyle().getDataFormatString()).contains("Q");
                            }
                            case "FECHA", "FECHA_HORA" -> {
                                assertThat(DateUtil.isCellDateFormatted(celda)).isTrue();
                                var fecha = celda.getLocalDateTimeCellValue();
                                assertThat(tipo.equals("FECHA") ? fecha.toLocalDate() : fecha)
                                        .isEqualTo(tipo.equals("FECHA") ? LocalDate.parse(esperado.asString())
                                                : LocalDateTime.parse(esperado.asString()));
                            }
                            default -> fail("Tipo de reporte inesperado: " + tipo);
                        }
                    }
                }
            }
            var formula = libro.getSheetAt(2).getRow(1).getCell(0);
            assertThat(formula.getCellType()).isEqualTo(CellType.STRING);
            assertThat(formula.getStringCellValue()).isEqualTo("=1+1");
        }
        mvc.perform(get("/api/auditoria/exportaciones").session(session)).andExpect(status().isOk())
                .andExpect(jsonPath("$[0].hojas[0].filas").value(3))
                .andExpect(jsonPath("$[0].hojas[0].modo").value("consolidada"))
                .andExpect(jsonPath("$[0].hojas[0].entidadesRelacionadas",
                        org.hamcrest.Matchers.contains("demandados", "grupos", "expedientes")))
                .andExpect(jsonPath("$[0].hojas[4].entidad").value("expedientes"));
        assertThat(jdbc.queryForObject("""
                select hojas::text from auditoria_exportaciones_reportes where actor_id = ?
                """, String.class, admin.getId())).doesNotContain(codigoGrupo, "Documento A", "filtros", "=1+1");
    }

    @Test
    void leeEventosHistoricosSinReescribirlos() throws Exception {
        var id = jdbc.queryForObject("""
                insert into auditoria_exportaciones_reportes(actor_id,rol,hojas,filas,bytes,resultado)
                values (?, 'Admin', '[{"entidad":"expedientes","filas":1}]'::jsonb, 1, 123, 'GENERADO') returning id
                """, Long.class, admin.getId());
        try {
            mvc.perform(get("/api/auditoria/exportaciones").session(session)).andExpect(status().isOk())
                    .andExpect(jsonPath("$[0].id").value(id.intValue()))
                    .andExpect(jsonPath("$[0].hojas[0].modo").value("independiente"))
                    .andExpect(jsonPath("$[0].hojas[0].entidadesRelacionadas").isEmpty());
            assertThat(jdbc.queryForObject("""
                    select jsonb_exists(hojas->0, 'modo') from auditoria_exportaciones_reportes where id = ?
                    """, Boolean.class, id)).isFalse();
        } finally {
            jdbc.update("delete from auditoria_exportaciones_reportes where id = ?", id);
        }
    }

    private int crearGrupoReporte(String codigo) {
        return jdbc.queryForObject("insert into grupos(codigo) values (?) returning id", Integer.class, codigo);
    }

    private ResultActions vistaConsolidada(String entidad, String columnas, String opciones) throws Exception {
        return mvc.perform(reporte(solicitudConsolidada(entidad, columnas, opciones))).andExpect(status().isOk());
    }

    private static String solicitudConsolidada(String entidad, String columnas, String opciones) {
        return """
                {"modo":"consolidada","entidad":"%s","columnas":[%s]%s}
                """.formatted(entidad, columnas, opciones);
    }

    private org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder reporte(String body) {
        return post("/api/reportes/previsualizar").session(session).with(csrf().asHeader())
                .contentType("application/json").content(body);
    }

    @ParameterizedTest
    @ValueSource(strings = {"Admin", "Asistente", "Asesor legal", "Gerente de sucursal",
            "Gerencia general", "Auditoria", "Jefe de operaciones"})
    void exportacionesConservanElAlcanceYAcreditanActor(String rol) throws Exception {
        boolean local = Set.of("Asistente", "Asesor legal", "Gerente de sucursal").contains(rol);
        var usuario = usuarios.saveAndFlush(new Usuario("Usuario exportador", UUID.randomUUID() + "@example.test",
                HASH, roles.findByNombre(rol).orElseThrow(), local ? a : null));
        var sesionReporte = login(usuario);
        try {
            String hoja = """
                    {"entidad":"demandados","columnas":["sucursal","nombre"],
                     "filtros":[{"campo":"sucursal","operador":"contiene","valor":"%s"}],
                     "orden":[{"campo":"sucursal","direccion":"desc"}]}
                    """.formatted(a.getCodigo().substring(1));
            byte[] bytes = mvc.perform(exportar("{\"hojas\":[" + hoja + "]}").session(sesionReporte))
                    .andExpect(status().isOk())
                    .andExpect(header().string("Cache-Control", "no-store"))
                    .andExpect(header().string("Content-Disposition", "attachment; filename=\"reportes-webjudicial.xlsx\""))
                    .andExpect(content().contentType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"))
                    .andReturn().getResponse().getContentAsByteArray();
            try (var libro = abrirExcel(bytes)) {
                var datos = libro.getSheetAt(0);
                assertThat(datos.getLastRowNum()).isEqualTo(local ? 1 : 2);
                assertThat(datos.getRow(1).getCell(0).getStringCellValue())
                        .isEqualTo(local ? a.getCodigo() : b.getCodigo());
            }
            var eventos = get("/api/auditoria/exportaciones").session(sesionReporte);
            mvc.perform(eventos).andExpect(status().is("Admin".equals(rol) ? 200 : 403));
            mvc.perform(get("/api/auditoria/exportaciones").session(session))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$[0].actorId").value(usuario.getId()))
                    .andExpect(jsonPath("$[0].rol").value(rol))
                    .andExpect(jsonPath("$[0].filas").value(local ? 1 : 2))
                    .andExpect(jsonPath("$[0].bytes").value(bytes.length))
                    .andExpect(jsonPath("$[0].hojas[0].entidad").value("demandados"))
                    .andExpect(jsonPath("$[0].resultado").value("GENERADO"))
                    .andExpect(jsonPath("$[0].hojas[0].filtros").doesNotExist());
            var alcanceAuditado = jdbc.queryForObject(
                    "select sucursal_id from auditoria_exportaciones_reportes where actor_id = ?",
                    Integer.class, usuario.getId());
            assertThat(alcanceAuditado).isEqualTo(local ? a.getId() : null);
            var consolidada = hoja.replace("{\"entidad\"", "{\"modo\":\"consolidada\",\"entidad\"");
            var bytesConsolidados = mvc.perform(exportar("{\"hojas\":[" + consolidada + "]}")
                            .session(sesionReporte))
                    .andExpect(status().isOk()).andReturn().getResponse().getContentAsByteArray();
            try (var libro = abrirExcel(bytesConsolidados)) {
                var datos = libro.getSheetAt(0);
                assertThat(datos.getLastRowNum()).isEqualTo(local ? 1 : 2);
                assertThat(datos.getRow(0).getCell(0).getStringCellValue()).isEqualTo("Expediente · Código de sucursal");
                assertThat(datos.getRow(1).getCell(0).getStringCellValue())
                        .isEqualTo(local ? a.getCodigo() : b.getCodigo());
            }
            mvc.perform(get("/api/auditoria/exportaciones").session(session)).andExpect(status().isOk())
                    .andExpect(jsonPath("$[0].actorId").value(usuario.getId()))
                    .andExpect(jsonPath("$[0].hojas[0].modo").value("consolidada"))
                    .andExpect(jsonPath("$[0].hojas[0].entidadesRelacionadas[0]").value("expedientes"));
        } finally {
            jdbc.update("delete from auditoria_exportaciones_reportes where actor_id = ?", usuario.getId());
            jdbc.update("delete from auditoria where usuario_id = ? and accion = 'ENTREGAR_REPORTE'", usuario.getId());
            sesiones.invalidar(sesionReporte);
            usuarios.deleteById(usuario.getId());
        }
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void exportacionGeneradaNoSeEntregaTrasRevocarOCambiarSucursal(boolean desactivar) throws Exception {
        var sesionReporte = login(asistente);
        int actor = asistente.getId();
        var generado = new CountDownLatch(1);
        var continuar = new CountDownLatch(1);
        doAnswer(llamada -> {
            generado.countDown();
            assertThat(continuar.await(10, TimeUnit.SECONDS)).isTrue();
            return llamada.callRealMethod();
        }).when(auditoriaExportaciones).registrar(argThat(auditoria -> auditoria.usuarioId() == actor),
                anyList(), anyInt(), anyInt(), eq(AuditoriaExportaciones.Resultado.GENERADO));
        try (var ejecutor = Executors.newSingleThreadExecutor()) {
            var respuesta = ejecutor.submit(() -> mvc.perform(exportar("""
                    {"hojas":[{"entidad":"demandados","columnas":["nombre"]}]}
                    """).session(sesionReporte)).andReturn().getResponse());
            try {
                assertThat(generado.await(10, TimeUnit.SECONDS)).isTrue();
                if (desactivar) jdbc.update("update usuarios set activo=false where id=?", actor);
                else jdbc.update("update usuarios set sucursal_id=? where id=?", b.getId(), actor);
            } finally {
                continuar.countDown();
            }
            var rechazo = respuesta.get(10, TimeUnit.SECONDS);
            assertThat(rechazo.getStatus()).isEqualTo(401);
            assertThat(rechazo.getHeader("Content-Disposition")).isNull();
            assertThat(rechazo.getContentAsString()).doesNotContain("Demandado A", "Demandado B");
            long exportacion = jdbc.queryForObject("""
                    select id from auditoria_exportaciones_reportes
                    where actor_id=? and sucursal_id=? and resultado='GENERADO'
                    """, Long.class, actor, a.getId());
            assertThat(jdbc.queryForList("""
                    select accion from auditoria where usuario_id=?
                        and valor_nuevo->>'exportacionId' = cast(? as text)
                    """, String.class, actor, exportacion)).containsExactly("DENEGAR_ENTREGA");
        } finally {
            jdbc.update("update usuarios set activo=true, sucursal_id=? where id=?", a.getId(), actor);
            jdbc.update("delete from auditoria where usuario_id=? and accion='DENEGAR_ENTREGA'", actor);
            jdbc.update("delete from auditoria_exportaciones_reportes where actor_id=?", actor);
            sesiones.invalidar(sesionReporte);
        }
    }

    @Test
    void exportacionCoincideConVistaPreviaYConservaTiposYOrden() throws Exception {
        jdbc.update("update actuaciones set descripcion = '=1+1' where id = ?", aa.getId());
        jdbc.update("update casos set no_expediente = '000005' where id = ?", ca.getId());
        jdbc.update("update demandados set monto_demanda = 1234.56 where id = ?", da.getId());
        String filtro = "\"filtros\":[{\"campo\":\"sucursal\",\"operador\":\"eq\",\"valor\":\"" + a.getCodigo() + "\"}]";
        String actuaciones = "{\"entidad\":\"actuaciones\",\"columnas\":[\"descripcion\",\"fecha\"]," + filtro + "}";
        String casos = "{\"entidad\":\"expedientes\",\"columnas\":[\"numeroExpediente\",\"correlativo\"]," + filtro + "}";
        String demandados = "{\"entidad\":\"demandados\",\"columnas\":[\"montoDemanda\"]," + filtro + "}";
        mvc.perform(reporte(actuaciones)).andExpect(status().isOk()).andExpect(jsonPath("$.filas[0][0]").value("=1+1"));
        try {
            var bytes = mvc.perform(exportar("{\"hojas\":[" + actuaciones + "," + casos + "," + demandados + "]}"))
                    .andExpect(status().isOk()).andReturn().getResponse().getContentAsByteArray();
            try (var libro = abrirExcel(bytes)) {
                assertThat(libro.getNumberOfSheets()).isEqualTo(3);
                assertThat(libro.getSheetName(0)).isEqualTo("Actuaciones");
                assertThat(libro.getSheetName(1)).isEqualTo("Expedientes");
                assertThat(libro.getSheetName(2)).isEqualTo("Demandados");
                var primera = libro.getSheetAt(0);
                assertThat(primera.getRow(0).getCell(0).getStringCellValue()).isEqualTo("Descripción");
                assertThat(primera.getPaneInformation().isFreezePane()).isTrue();
                assertThat(primera.getCTWorksheet().getAutoFilter().getRef()).isEqualTo("A1:B2");
                assertThat(primera.getRow(1).getCell(0).getStringCellValue()).isEqualTo("=1+1");
                assertThat(primera.getRow(1).getCell(1).getLocalDateTimeCellValue().toLocalDate())
                        .isEqualTo(LocalDate.of(2026, 1, 1));
                assertThat(libro.getSheetAt(1).getRow(1).getCell(0).getStringCellValue()).isEqualTo("000005");
                var moneda = libro.getSheetAt(2).getRow(1).getCell(0);
                assertThat(moneda.getNumericCellValue()).isEqualTo(1234.56);
                assertThat(moneda.getCellStyle().getDataFormatString()).contains("Q");
            }
        } finally {
            jdbc.update("delete from auditoria_exportaciones_reportes where actor_id = ?", admin.getId());
        }
    }

    @Test
    void exportacionRechazaSimulacionColumnasNoPermitidasYCsrfAusente() throws Exception {
        String valido = """
                {"hojas":[{"modo":"consolidada","entidad":"expedientes","columnas":["correlativo"]}]}
                """;
        mvc.perform(exportar("{\"hojas\":[{\"entidad\":\"documentos\",\"columnas\":[\"ruta\"]}]}"))
                .andExpect(status().isBadRequest());
        mvc.perform(exportar("""
                {"hojas":[{"modo":"consolidada","entidad":"documentos","columnas":["documento.nombre"],
                           "filtros":[{"campo":"demandado.capital","operador":"gte","valor":0}]}]}
                """)).andExpect(status().isBadRequest());
        mvc.perform(post("/api/reportes/exportar").session(session)
                        .contentType("application/json").content(valido))
                .andExpect(status().isForbidden());
        cambiar("Admin", null);
        mvc.perform(exportar(valido).header(VistaPreviaService.REVISION, "0")).andExpect(status().isConflict());
        mvc.perform(exportar(valido).header(VistaPreviaService.REVISION, revision)).andExpect(status().isForbidden());
        assertThat(jdbc.queryForObject("select count(*) from auditoria_exportaciones_reportes where actor_id = ?",
                Integer.class, admin.getId())).isZero();
    }

    @Test
    void exportacionRechazaTextoExcesivoYAuditaSinGuardarSuContenido() throws Exception {
        jdbc.update("update actuaciones set descripcion = repeat('x', 32768) where id = ?", aa.getId());
        try {
            String body = """
                    {"hojas":[{"entidad":"expedientes","columnas":["correlativo"]},
                              {"modo":"consolidada","entidad":"actuaciones","columnas":["descripcion"],
                      "filtros":[{"campo":"sucursal","operador":"eq","valor":"%s"}]}]}
                    """.formatted(a.getCodigo());
            mvc.perform(exportar(body)).andExpect(status().is(422))
                    .andExpect(header().doesNotExist("Content-Disposition"));
            mvc.perform(get("/api/auditoria/exportaciones").session(session))
                    .andExpect(status().isOk()).andExpect(jsonPath("$[0].actorId").value(admin.getId()))
                    .andExpect(jsonPath("$[0].resultado").value("RECHAZADO"))
                    .andExpect(jsonPath("$[0].hojas[1].entidad").value("actuaciones"))
                    .andExpect(jsonPath("$[0].hojas[1].modo").value("consolidada"));
        } finally {
            jdbc.update("delete from auditoria_exportaciones_reportes where actor_id = ?", admin.getId());
        }
    }

    @Test
    void exportacionRechazaLaHojaQueExcede25000Filas() throws Exception {
        jdbc.update("""
                insert into demandados (caso_id, nombre)
                select ?, 'Sintético ' || numero from generate_series(1, 25000) numero
                """, ca.getId());
        try {
            String body = """
                    {"hojas":[{"entidad":"demandados","columnas":["nombre"],
                      "filtros":[{"campo":"sucursal","operador":"eq","valor":"%s"}]}]}
                    """.formatted(a.getCodigo());
            mvc.perform(exportar(body)).andExpect(status().is(422))
                    .andExpect(header().doesNotExist("Content-Disposition"));
            mvc.perform(exportar(body.replace("{\"entidad\"", "{\"modo\":\"consolidada\",\"entidad\"")))
                    .andExpect(status().is(422)).andExpect(header().doesNotExist("Content-Disposition"));
        } finally {
            jdbc.update("delete from auditoria_exportaciones_reportes where actor_id = ?", admin.getId());
            jdbc.update("delete from demandados where caso_id = ? and id <> ?", ca.getId(), da.getId());
        }
    }

    private org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder exportar(String body) {
        return post("/api/reportes/exportar").session(session).with(csrf().asHeader())
                .contentType("application/json").content(body);
    }

    private static org.apache.poi.xssf.usermodel.XSSFWorkbook abrirExcel(byte[] bytes) throws java.io.IOException {
        return new org.apache.poi.xssf.usermodel.XSSFWorkbook(new java.io.ByteArrayInputStream(bytes));
    }

    MockHttpSession login(Usuario usuario) throws Exception {
        return (MockHttpSession) mvc.perform(post("/api/auth/login").with(csrf().asHeader()).contentType("application/json")
                .content(JsonMapper.builder().build().writeValueAsString(Map.of("correo", usuario.getCorreo(), "contrasena", PASSWORD))))
                .andExpect(status().isOk()).andReturn().getRequest().getSession(false);
    }
    @AfterEach void limpiar() {
        SecurityContextHolder.clearContext(); sesiones.invalidar(session);
        new TransactionTemplate(manager).executeWithoutResult(status -> {
            documentos.deleteAllById(List.of(doca.getId(), docb.getId()));
            actuaciones.deleteAllById(List.of(aa.getId(), ab.getId()));
            demandados.deleteAllById(List.of(da.getId(), db.getId()));
            casos.deleteAllById(List.of(ca.getId(), cb.getId()));
            jdbc.update("delete from auditoria where usuario_id in (?,?) and accion in ('ENTREGAR_REPORTE','DENEGAR_ENTREGA','FALLAR_ENTREGA')",
                    admin.getId(), asistente.getId());
            usuarios.deleteAllById(List.of(admin.getId(), asistente.getId()));
            sucursales.deleteAllById(List.of(a.getId(), b.getId()));
        });
    }
    String me() throws Exception {
        var result = mvc.perform(get("/api/auth/me").session(session)).andExpect(status().isOk())
                .andExpect(jsonPath("usuario.id").value(admin.getId())).andReturn();
        revision = JsonMapper.builder().build().readTree(result.getResponse().getContentAsString()).get("vistaPrevia").get("revision").asString();
        return result.getResponse().getContentAsString();
    }
    void cambiar(String rol, Integer sucursalId) throws Exception {
        var body = new HashMap<String, Object>(); body.put("rolId", roles.findByNombre(rol).orElseThrow().getId()); body.put("sucursalId", sucursalId);
        mvc.perform(post("/api/auth/preview/switch").session(session).with(csrf().asHeader())
                .header(VistaPreviaService.REVISION, revision).contentType("application/json")
                .content(JsonMapper.builder().build().writeValueAsString(body))).andExpect(status().isNoContent());
        me();
    }
    @ParameterizedTest @ValueSource(strings = {"Admin", "Asistente", "Asesor legal", "Gerente de sucursal", "Gerencia general", "Auditoria", "Jefe de operaciones"})
    void sieteRolesAplicanEnHttpYConsultasSinModificarIdentidad(String rol) throws Exception {
        boolean global = Set.of("Admin", "Gerencia general", "Auditoria", "Jefe de operaciones").contains(rol);
        cambiar(rol, global ? null : a.getId());
        mvc.perform(get("/api/casos").session(session).header(VistaPreviaService.REVISION, revision).param("sucursalId", b.getId().toString()))
                .andExpect(status().isOk()).andExpect(jsonPath("$[?(@.id == " + ca.getId() + ")]").isNotEmpty());
        mvc.perform(get("/api/casos/"+cb.getId()).session(session).header(VistaPreviaService.REVISION, revision))
                .andExpect(status().is(global ? 200 : 404));
        for (var recurso : List.of(new Object[]{"demandados", da.getId(), db.getId()},
                new Object[]{"actuaciones", aa.getId(), ab.getId()}, new Object[]{"documentos", doca.getId(), docb.getId()})) {
            mvc.perform(get("/api/" + recurso[0] + "/" + recurso[1]).session(session).header(VistaPreviaService.REVISION, revision))
                    .andExpect(status().isOk());
            mvc.perform(get("/api/" + recurso[0] + "/" + recurso[2]).session(session).header(VistaPreviaService.REVISION, revision))
                    .andExpect(status().is(global ? 200 : 404));
            mvc.perform(get("/api/" + recurso[0]).param("casoId", cb.getId().toString()).session(session).header(VistaPreviaService.REVISION, revision))
                    .andExpect(status().is(global ? 200 : 404));
        }
        mvc.perform(get("/api/usuarios").session(session).header(VistaPreviaService.REVISION, revision))
                .andExpect(status().is(rol.equals("Admin") ? 200 : 403));
        mvc.perform(get("/api/auditoria").session(session).header(VistaPreviaService.REVISION, revision))
                .andExpect(status().is(rol.equals("Admin") ? 200 : 403));
        if (!global) {
            cambiar(rol, b.getId());
            mvc.perform(get("/api/casos/"+ca.getId()).session(session).header(VistaPreviaService.REVISION, revision)).andExpect(status().isNotFound());
            mvc.perform(get("/api/casos/"+cb.getId()).session(session).header(VistaPreviaService.REVISION, revision)).andExpect(status().isOk());
        }
        var actual = usuarios.findByCorreo(admin.getCorreo()).orElseThrow();
        assertThat(actual.getRol().getNombre()).isEqualTo("Admin"); assertThat(actual.getSucursal()).isNull();
        assertThat(actual.getContrasenaHash()).isEqualTo(HASH); assertThat(actual.getVersion()).isEqualTo(admin.getVersion());
    }
    @ParameterizedTest @ValueSource(strings = {"Admin", "Asistente", "Asesor legal", "Gerente de sucursal", "Gerencia general", "Auditoria", "Jefe de operaciones"})
    void deniegaTodaEscrituraHttpIncluidoAdminYLoginDuranteVista(String rol) throws Exception {
        var antes = snapshot();
        cambiar(rol, Set.of("Admin", "Gerencia general", "Auditoria", "Jefe de operaciones").contains(rol) ? null : a.getId());
        for (String modulo : List.of("casos", "grupos", "demandados", "actuaciones", "documentos", "usuarios", "roles", "sucursales", "estados", "oficiales", "tiposJuicio", "tiposGarantia", "auditoria")) {
            for (String method : List.of("POST", "PUT", "PATCH", "DELETE")) {
                mvc.perform(request(org.springframework.http.HttpMethod.valueOf(method), "/api/"+modulo)
                        .session(session).with(csrf().asHeader()).header(VistaPreviaService.REVISION, revision)
                        .contentType("application/json").content("{}")).andExpect(status().isForbidden());
            }
        }
        mvc.perform(post("/api/auth/login").session(session).with(csrf().asHeader()).contentType("application/json").content("{}"))
                .andExpect(status().isForbidden());
        for (String ruta : List.of("/api/casos/registro-completo", "/api/casos/" + ca.getId() + "/grupo"))
            mvc.perform(post(ruta).session(session).with(csrf().asHeader()).header(VistaPreviaService.REVISION, revision)
                    .contentType("application/json").content("{}")).andExpect(status().isForbidden());
        assertThat(casos.findById(ca.getId()).orElseThrow().getVersion()).isEqualTo(ca.getVersion());
        assertThat(snapshot()).isEqualTo(antes);
    }
    Map<String, String> snapshot() {
        var result = new LinkedHashMap<String, String>();
        for (String table : List.of("casos", "demandados", "grupos", "actuaciones", "documentos", "usuarios", "roles",
                "sucursales", "estados", "oficiales", "tipos_juicio", "tipos_garantia", "auditoria"))
            result.put(table, jdbc.queryForObject("select md5(coalesce(jsonb_agg(to_jsonb(t) order by id)::text, '[]')) from " + table + " t", String.class));
        return result;
    }
    @Test void serviciosYPostgresRechazanEscriturasInclusoConTransaccionMarcadaLectura() throws Exception {
        cambiar("Asistente", a.getId());
        var token = UsernamePasswordAuthenticationToken.authenticated(admin.getId().toString(), null, List.of());
        token.setDetails(new VistaPreviaDto(true, true, roles.findByNombre("Asistente").orElseThrow().getId(), "Asistente", a.getId(), revision));
        SecurityContextHolder.getContext().setAuthentication(token);
        try {
            assertThat(acceso.lectura().sucursalId()).isEqualTo(a.getId());
            assertThatThrownBy(acceso::escritura).isInstanceOf(org.springframework.security.access.AccessDeniedException.class);
            assertThatThrownBy(() -> catalogo.crear(new SucursalDto(null, "BLOCKED", "No crear"))).isInstanceOf(RuntimeException.class);
            var tx = new TransactionTemplate(manager); tx.setReadOnly(true);
            String readOnly = tx.execute(status -> jdbc.queryForObject("show transaction_read_only", String.class));
            assertThat(readOnly).isEqualTo("on");
            assertThatThrownBy(() -> tx.executeWithoutResult(status -> jdbc.update("update casos set correlativo=2 where id=?", ca.getId())))
                    .hasRootCauseInstanceOf(java.sql.SQLException.class);
        } finally { SecurityContextHolder.clearContext(); }
        assertThat(sucursales.existsByCodigo("BLOCKED")).isFalse();
        assertThat(casos.findById(ca.getId()).orElseThrow().getCorrelativo()).isEqualTo(1);
    }
    @Test void csrfAdminLocalYValoresValidados() throws Exception {
        mvc.perform(get("/api/auth/preview/roles").session(session)).andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(7));
        mvc.perform(post("/api/auth/preview/switch").session(session).contentType("application/json").content("{}"))
                .andExpect(status().isForbidden());
        for (String body : List.of("{\"rolId\":999999}", "{\"rolId\":2}", "{\"rolId\":2,\"sucursalId\":999999}"))
            mvc.perform(post("/api/auth/preview/switch").session(session).with(csrf().asHeader()).contentType("application/json").content(body))
                    .andExpect(status().isBadRequest());
        mvc.perform(get("/api/auth/preview/roles").session(session).with(request -> { request.setRemoteAddr("192.0.2.1"); return request; }))
                .andExpect(status().isNotFound());
        var other = login(asistente);
        try {
            mvc.perform(get("/api/auth/preview/roles").session(other)).andExpect(status().isForbidden());
        } finally { sesiones.invalidar(other); }
    }
    @Test void recargaRevisionRetornoYCierreNoRevivenVista() throws Exception {
        String fin = JsonMapper.builder().build().readTree(me()).get("expiresAt").asString();
        cambiar("Asistente", a.getId());
        assertThat(me()).contains("\"activa\":true", "\"rol\":\"Asistente\"", fin);
        mvc.perform(get("/api/casos").session(session).header(VistaPreviaService.REVISION, "0"))
                .andExpect(status().isConflict()).andExpect(jsonPath("code").value("PREVIEW_CONTEXT_CHANGED"));
        mvc.perform(post("/api/auth/preview/exit").session(session).with(csrf().asHeader()).header(VistaPreviaService.REVISION, revision))
                .andExpect(status().isNoContent());
        assertThat(me()).contains("\"activa\":false", fin);
        mvc.perform(get("/api/usuarios").session(session).header(VistaPreviaService.REVISION, revision)).andExpect(status().isOk());
        cambiar("Auditoria", null);
        mvc.perform(post("/api/auth/logout").session(session).with(csrf().asHeader())).andExpect(status().isNoContent());
        assertThat(session.isInvalid()).isTrue();
    }
    @Test void caducidadYRevocacionDelAdminOriginalSiguenVigentes() throws Exception {
        cambiar("Asistente", a.getId());
        when(clock.instant()).thenReturn(NOW.plusSeconds(3600));
        mvc.perform(get("/api/auth/me").session(session)).andExpect(status().isUnauthorized());
        when(clock.instant()).thenReturn(NOW); session = login(admin); revision = "0";
        cambiar("Auditoria", null);
        new TransactionTemplate(manager).executeWithoutResult(status -> sesiones.revocarUsuario(admin.getId(), "PRUEBA"));
        mvc.perform(get("/api/auth/me").session(session)).andExpect(status().isUnauthorized());
    }
    @Test void cambioEsperaPeticionesAnterioresDeLaMismaSesion() throws Exception {
        var started = new CountDownLatch(1);
        try (var pool = Executors.newSingleThreadExecutor()) {
            Future<MvcResult> future;
            synchronized (sesiones.monitorContexto(session)) {
                future = pool.submit(() -> { started.countDown(); return mvc.perform(post("/api/auth/preview/switch").session(session)
                        .with(csrf().asHeader()).contentType("application/json").content("{\"rolId\":1}")).andReturn(); });
                assertThat(started.await(5, TimeUnit.SECONDS)).isTrue();
                assertThatThrownBy(() -> future.get(150, TimeUnit.MILLISECONDS)).isInstanceOf(TimeoutException.class);
            }
            assertThat(future.get(10, TimeUnit.SECONDS).getResponse().getStatus()).isEqualTo(204);
        }
    }
}
