package com.ffdl.webjudicial.historico;

import static com.ffdl.webjudicial.historico.controller.HistoricalPreviewController.PATH;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doCallRealMethod;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import com.ffdl.webjudicial.auth.config.SesionConfig;
import com.ffdl.webjudicial.auth.dto.SesionResponse;
import com.ffdl.webjudicial.auth.dto.UsuarioAutenticadoDto;
import com.ffdl.webjudicial.auth.dto.VistaPreviaDto;
import com.ffdl.webjudicial.auth.security.SecurityErrors;
import com.ffdl.webjudicial.auth.security.SesionCookies;
import com.ffdl.webjudicial.auth.service.SesionService;
import com.ffdl.webjudicial.auth.service.UsuarioSecurityService;
import com.ffdl.webjudicial.auth.service.VistaPreviaService;
import com.ffdl.webjudicial.config.SecurityConfig;
import com.ffdl.webjudicial.historico.config.HistoricalPreviewMultipart;
import com.ffdl.webjudicial.historico.controller.HistoricalPreviewController;
import com.ffdl.webjudicial.historico.dto.HistoricalPreview.CatalogApplicability;
import com.ffdl.webjudicial.historico.dto.HistoricalPreview.ComparisonStatus;
import com.ffdl.webjudicial.historico.service.HistoricalPreviewAnalyzer;
import com.ffdl.webjudicial.historico.service.HistoricalPreviewCatalogs;
import com.ffdl.webjudicial.historico.service.HistoricalPreviewCatalogs.CatalogRow;
import com.ffdl.webjudicial.historico.service.HistoricalPreviewStore;
import com.ffdl.webjudicial.historico.service.HistoricalWorkbookReader;
import jakarta.servlet.http.Cookie;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Consumer;
import javax.sql.DataSource;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.apache.poi.xssf.usermodel.XSSFWorkbookType;
import org.junit.jupiter.api.*;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.web.session.HttpSessionDestroyedEvent;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.junit.jupiter.web.SpringJUnitWebConfig;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;
import org.springframework.web.servlet.config.annotation.EnableWebMvc;
import tools.jackson.databind.json.JsonMapper;

@SpringJUnitWebConfig(HistoricalPreviewHttpTests.Config.class)
class HistoricalPreviewHttpTests {
    private static final AtomicLong RUN = new AtomicLong();
    private static final JsonMapper JSON = JsonMapper.builder().build();
    private static final String BOUNDARY = "historical-test-boundary";
    @Autowired WebApplicationContext context;
    @Autowired SesionCookies cookies;
    @MockitoBean SesionService sessions;
    @MockitoBean VistaPreviaService contexts;
    @MockitoBean UsuarioSecurityService users;
    @MockitoBean Clock clock;
    @MockitoBean DataSource database;
    private MockMvc mvc;
    private Instant now;

    @Configuration(proxyBeanMethods = false)
    @EnableWebMvc
    @EnableWebSecurity
    @Import({SecurityConfig.class, SesionConfig.class, SecurityErrors.class, SesionCookies.class,
            HistoricalPreviewMultipart.class, HistoricalPreviewController.class,
            HistoricalPreviewAnalyzer.class, HistoricalPreviewStore.class})
    static class Config {}

    @BeforeEach
    void init() {
        mvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
        now = Instant.parse("2026-01-01T00:00:00Z").plusSeconds(1800 * RUN.incrementAndGet());
        when(clock.instant()).thenReturn(now);
        when(contexts.describir(any(), any())).thenAnswer(call -> call.getArgument(0));
        when(contexts.estado(any())).thenAnswer(call ->
                call.<jakarta.servlet.http.HttpSession>getArgument(0).getAttribute("vista"));
        doCallRealMethod().when(contexts).exigirRevision(any(), any());
    }

    @AfterEach
    void sinConexionDeBaseDeDatos() { verifyNoInteractions(database); }

    @Test
    void conservaLosResultadosDeH1YDevuelvePaginasRealesEnOrden() throws Exception {
        var admin = admin(1, "Admin", false);
        byte[] bytes = book(false, wb -> {});
        var h1 = new HistoricalWorkbookReader().read(bytes, "synthetic");
        assertThat(h1.cases()).hasSize(2);
        assertThat(h1.actions()).hasSize(2);
        String id = capture(admin, bytes, "archivo.xlsx")
                .andExpect(jsonPath("$.dryRun").value(true)).andExpect(jsonPath("$.sheets").value(3))
                .andExpect(jsonPath("$.cases").value(h1.cases().size())).andExpect(jsonPath("$.parties").value(3))
                .andExpect(jsonPath("$.linkedActions").value(h1.actions().size())).andExpect(jsonPath("$.pendingActions").value(0))
                .andReturn().getResponse().getContentAsString();
        id = JSON.readTree(id).path("id").asString();
        mvc.perform(read(admin, id + "/expedientes").param("page", "1").param("size", "1"))
                .andExpect(status().isOk()).andExpect(header().string("Cache-Control", "no-store"))
                .andExpect(jsonPath("$.items[0].origin.row").value(3)).andExpect(jsonPath("$.total").value(2));
        mvc.perform(read(admin, id + "/actuaciones"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.items[0].descriptionSource.origin.column").value(2));
        mvc.perform(read(admin, id + "/incidencias").param("size", "999"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("PAGE_INVALID"));
        mvc.perform(read(admin, id + "/correspondencias-agrupadas/1/decisiones"))
                .andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("DECISION_REGISTRY_DISABLED"));
        mvc.perform(read(admin, id + "/migracion-laboratorio"))
                .andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("MIGRATION_DISABLED"));
    }

    @Test
    void filtraRelacionesVerificadasYConservaIncidenciasSinExpediente() throws Exception {
        var admin = admin(1, "Admin", false);
        byte[] bytes = book(false, wb -> {
            var sheet = wb.getSheetAt(1);
            sheet.createRow(2).createCell(0).setCellValue("2020-11-20");
            var pending = sheet.createRow(3);
            pending.createCell(0).setCellValue("fecha pendiente");
            pending.createCell(1).setCellValue("Gestión sintética pendiente");
            wb.createSheet("Hoja auxiliar").createRow(0).createCell(0).setCellValue("Dato sintético");
        });
        var report = capture(admin, bytes, "archivo.xlsx").andReturn().getResponse().getContentAsString();
        String id = JSON.readTree(report).path("id").asString();
        mvc.perform(read(admin, id + "/actuaciones").param("caseNumber", "1").param("status", "ASSOCIATED"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.total").value(1))
                .andExpect(jsonPath("$.items[0].caseNumber").value(1));
        mvc.perform(read(admin, id + "/actuaciones").param("status", "PENDING"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.items[0].reason").value("DATE_REQUIRES_REVIEW"));
        mvc.perform(read(admin, id + "/actuaciones").param("status", "OMITTED"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.total").value(1))
                .andExpect(jsonPath("$.items[0].reason").value("MISSING_DESCRIPTION"));
        mvc.perform(read(admin, id + "/incidencias").param("caseNumber", "1").param("severity", "WARNING").param("size", "1"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.items[0].caseNumber").value(1));
        var origin = mvc.perform(read(admin, id + "/incidencias"))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        assertThat(JSON.readTree(origin).path("items").valueStream().toList()).anySatisfy(i -> {
            assertThat(i.path("code").asString()).isEqualTo("UNRECOGNIZED_SHEET");
            assertThat(i.path("caseNumber").isNull()).isTrue();
            assertThat(i.path("actionNumber").isNull()).isTrue();
        }).anySatisfy(i -> {
            assertThat(i.path("category").asString()).isEqualTo("ACTION");
            assertThat(i.path("actionNumber").asInt()).isPositive();
        });
        mvc.perform(read(admin, id + "/referencias-catalogo").param("caseNumber", "2").param("size", "1").param("page", "1"))
                .andExpect(status().isOk()).andExpect(header().string("Cache-Control", "no-store"))
                .andExpect(jsonPath("$.total").value(5)).andExpect(jsonPath("$.items[0].caseNumber").value(2))
                .andExpect(jsonPath("$.items[0].reference.comparison.status").value("NOT_CHECKED"))
                .andExpect(jsonPath("$.items[0].reference.comparison.applicability").value("NOT_CHECKED"));
        mvc.perform(read(admin(2, "Admin", false), id + "/referencias-catalogo")).andExpect(status().isNotFound());
        mvc.perform(read(admin(3, "Asistente", false), id + "/referencias-catalogo")).andExpect(status().isForbidden());
        mvc.perform(read(admin(4, "Admin", true), id + "/referencias-catalogo")).andExpect(status().isForbidden());
    }

    @Test
    void comparaCatalogosSinteticosSinAprobarCorrespondencias() throws Exception {
        var bytes = book(false, wb -> {
            var sheet = wb.getSheetAt(0);
            var fields = Map.of("Juzgado", "Juzgado Sintético", "Oficial", "Persona Única",
                    "Tipo de juicio", "Juicio especial", "Tipo de garantía", "Garantía ausente", "Estado", "Desconocido");
            int column = 5;
            for (var field : fields.entrySet()) {
                sheet.getRow(0).createCell(column).setCellValue(field.getKey());
                sheet.getRow(1).createCell(column++).setCellValue(field.getValue());
            }
        });
        var snapshot = new HistoricalPreviewCatalogs.Snapshot(now, null, Map.of(
                "juzgados", List.of(new CatalogRow(4, "Juzgado Sintético", null)),
                "oficiales", List.of(new CatalogRow(6, "Persona Unica", null)),
                "tipos_juicio", List.of(new CatalogRow(11, "Juicio especial", null), new CatalogRow(18, "Juicio Especial", null)),
                "tipos_garantia", List.of(new CatalogRow(12, "Otra", null)), "estados", List.of()));
        var capture = new HistoricalPreviewAnalyzer(clock).analyze(bytes, "sintetico.xlsx", snapshot);
        assertThat(capture.summary().catalogSnapshot().queriedAt()).isEqualTo(now);
        var refs = capture.cases().getFirst().catalogs();
        assertThat(refs).extracting(ref -> ref.comparison().status()).containsExactlyInAnyOrder(ComparisonStatus.LITERAL,
                ComparisonStatus.PROPOSAL, ComparisonStatus.MULTIPLE, ComparisonStatus.NO_MATCH, ComparisonStatus.NOT_CHECKED);
        assertThat(refs).noneMatch(ref -> ref.status().name().equals("CONFIRMED"));
        assertThat(refs.stream().filter(ref -> ref.comparison().status() == ComparisonStatus.MULTIPLE).findFirst().orElseThrow()
                .comparison()).satisfies(comparison -> {
                    assertThat(comparison.exactMatch()).isTrue();
                    assertThat(comparison.applicability()).isEqualTo(CatalogApplicability.AMBIGUOUS);
                    assertThat(comparison.evidence()).extracting(candidate -> candidate.id()).containsExactly(11, 18);
                });
        assertThat(refs.stream().filter(ref -> ref.comparison().status() == ComparisonStatus.LITERAL).findFirst().orElseThrow()
                .comparison().applicability()).isEqualTo(CatalogApplicability.BLOCKED_UNVERIFIED_CONTINUITY);
    }

    @Test
    void huellasDeterministasAunqueCambieLaHoraYElOrdenDeEntrada() {
        var primero = new CatalogRow(41, "Juzgado Ágil", null);
        var segundo = new CatalogRow(42, "Juzgado Ágil II", null);
        var inicial = new HistoricalPreviewCatalogs.Snapshot(now, null, Map.of("juzgados", List.of(primero, segundo)));
        var posterior = new HistoricalPreviewCatalogs.Snapshot(now.plusSeconds(1), null, Map.of("juzgados", List.of(segundo, primero)));
        assertThat(posterior.info().queriedAt()).isNotEqualTo(inicial.info().queriedAt());
        assertThat(posterior.info().fingerprintVersion()).isEqualTo("sha256-v1");
        assertThat(posterior.info().catalogs()).isEqualTo(inicial.info().catalogs());
        assertThat(posterior.candidate("juzgados", 41)).isEqualTo(inicial.candidate("juzgados", 41));
        assertThat(inicial.candidate("juzgados", 41).orElseThrow().fingerprint()).matches("[0-9a-f]{64}");
    }

    @ParameterizedTest
    @ValueSource(strings = {"missing", "duplicate", "headers"})
    void rechazaResumenAusenteDuplicadoOConEncabezadosIncorrectos(String variant) throws Exception {
        var admin = admin(1, "Admin", false);
        byte[] bytes = book(false, wb -> {
            if (variant.equals("missing")) wb.removeSheetAt(0);
            else if (variant.equals("duplicate")) wb.cloneSheet(0);
            else wb.getSheetAt(0).getRow(0).getCell(0).setCellValue("Columna incorrecta");
        });
        mvc.perform(upload(admin, bytes, "archivo.xlsx", true))
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.code").value("SUMMARY_MISSING_OR_AMBIGUOUS"));
    }

    @Test
    void conservaCasosDuplicadosIncompletosYActuacionesSinVinculo() throws Exception {
        var admin = admin(1, "Admin", false);
        var bytes = book(false, wb -> {
            var sheet = wb.getSheetAt(0);
            sheet.getRow(2).getCell(0).setCellValue("001");
            sheet.getRow(2).getCell(4).setCellValue("Grupo y otros");
            var row = sheet.createRow(3);
            row.createCell(3).setCellValue("Pendiente");
        });
        capture(admin, bytes, "archivo.xlsx")
                .andExpect(jsonPath("$.possibleDuplicates").value(2))
                .andExpect(jsonPath("$.casesRequiringReview").value(3))
                .andExpect(jsonPath("$.casesWithUnresolvedParties").value(2))
                .andExpect(jsonPath("$.pendingActions").value(2));
    }

    @Test
    void conservaReferenciasDeCatalogosYFormulaOriginalSinAprobar() throws Exception {
        var admin = admin(1, "Admin", false);
        var bytes = book(false, wb -> {
            var header = wb.getSheetAt(0).getRow(0);
            var row = wb.getSheetAt(0).getRow(1);
            String[] fields = {"Juzgado", "Oficial", "Tipo de juicio", "Tipo de garantía", "Estado"};
            for (int i = 0; i < fields.length; i++) {
                header.createCell(i + 5).setCellValue(fields[i]);
                row.createCell(i + 5).setCellValue(i == 4 ? "desconocido" : "Referencia sintética");
            }
            row.getCell(5).setCellFormula("1+2");
            header.createCell(10).setCellValue("Oficial");
        });
        String id = createdId(admin, bytes, "archivo.xlsx");
        var result = mvc.perform(read(admin, id + "/expedientes")).andExpect(status().isOk()).andReturn();
        var refs = JSON.readTree(result.getResponse().getContentAsString()).path("items").get(0).path("catalogs");
        assertThat(refs.get(0).path("status").asString()).isEqualTo("UNKNOWN");
        assertThat(refs.get(1).path("source").path("original").asString()).isEqualTo("1+2");
        assertThat(refs.get(1).path("source").path("type").asString()).isEqualTo("FORMULA");
        assertThat(refs.get(2).path("status").asString()).isEqualTo("CONFLICT");
        assertThat(refs.get(3).path("status").asString()).isEqualTo("PENDING");
        assertThat(refs.get(4).path("status").asString()).isEqualTo("PENDING");
    }

    @Test
    void aceptaXlsmYControlaTipoZipYLimiteRealDeCarga() throws Exception {
        var admin = admin(1, "Admin", false);
        var xlsm = book(true, wb -> {});
        capture(admin, xlsm, "archivo.xlsm").andExpect(jsonPath("$.linkedActions").value(2));
        mvc.perform(upload(admin, xlsm, "archivo.xlsx", true)).andExpect(status().isUnsupportedMediaType());
        mvc.perform(upload(admin, new byte[]{1, 2, 3}, "archivo.xlsx", true)).andExpect(status().isUnprocessableContent());
        var malicious = new ByteArrayOutputStream();
        try (var zip = new java.util.zip.ZipOutputStream(malicious)) {
            zip.putNextEntry(new java.util.zip.ZipEntry("../archivo.xml"));
            zip.write(0);
        }
        mvc.perform(upload(admin, malicious.toByteArray(), "archivo.xlsx", true)).andExpect(status().isUnprocessableContent());
        mvc.perform(upload(admin, new byte[HistoricalWorkbookReader.MAX_BYTES + 1], "archivo.xlsx", true))
                .andExpect(status().isPayloadTooLarge());
    }

    @Test
    void exigeSesionAdminRealYCsrfEnElPost() throws Exception {
        var admin = admin(1, "Admin", false);
        var bytes = book(false, wb -> {});
        mvc.perform(upload(admin, bytes, "archivo.xlsx", false)).andExpect(status().isForbidden());
        mvc.perform(upload(admin(2, "Asistente", false), bytes, "archivo.xlsx", true)).andExpect(status().isForbidden());
        var simulacion = admin(1, "Admin", true);
        mvc.perform(upload(simulacion, bytes, "archivo.xlsx", true)).andExpect(status().isForbidden());
        mvc.perform(read(simulacion, java.util.UUID.randomUUID().toString())).andExpect(status().isForbidden());
        mvc.perform(get(PATH + "/" + java.util.UUID.randomUUID())).andExpect(status().isUnauthorized());
        when(sessions.validar(admin)).thenThrow(new BadCredentialsException("sesión vencida"));
        mvc.perform(read(admin, java.util.UUID.randomUUID().toString())).andExpect(status().isUnauthorized());
        mvc.perform(post(PATH + "/confirmar").session(admin)).andExpect(status().isForbidden());
    }

    @Test
    void aislaDosAdministradoresEnParaleloYRetiraPorLogoutOVencimiento() throws Exception {
        var uno = admin(1, "Admin", false);
        var dos = admin(2, "Admin", false);
        byte[] bytes = book(false, wb -> {});
        try (var executor = Executors.newFixedThreadPool(2)) {
            var futuroA = executor.submit(() -> createdId(uno, bytes, "uno.xlsx"));
            var futuroB = executor.submit(() -> createdId(dos, bytes, "dos.xlsx"));
            String idA = futuroA.get(15, TimeUnit.SECONDS), idB = futuroB.get(15, TimeUnit.SECONDS);
            assertThat(idA).isNotEqualTo(idB);
            mvc.perform(read(dos, idA)).andExpect(status().isNotFound());
            mvc.perform(read(admin(1, "Admin", false), idA)).andExpect(status().isNotFound());
            context.publishEvent(new HttpSessionDestroyedEvent(uno));
            mvc.perform(read(uno, idA)).andExpect(status().isNotFound());
            when(clock.instant()).thenReturn(now.plusSeconds(900));
            mvc.perform(read(dos, idB)).andExpect(status().isNotFound())
                    .andExpect(jsonPath("$.code").value("ANALYSIS_NOT_AVAILABLE"));
        }
    }

    private String createdId(MockHttpSession admin, byte[] bytes, String name) throws Exception {
        return JSON.readTree(capture(admin, bytes, name).andReturn().getResponse().getContentAsString()).path("id").asString();
    }

    private ResultActions capture(MockHttpSession admin, byte[] bytes, String name) throws Exception {
        return mvc.perform(upload(admin, bytes, name, true)).andExpect(status().isCreated())
                .andExpect(header().string("Cache-Control", "no-store"));
    }

    private MockHttpServletRequestBuilder upload(MockHttpSession admin, byte[] bytes, String name, boolean csrf)
            throws Exception {
        var content = new ByteArrayOutputStream();
        content.write(("--" + BOUNDARY + "\r\nContent-Disposition: form-data; name=\"file\"; filename=\""
                + name + "\"\r\nContent-Type: application/octet-stream\r\n\r\n").getBytes(StandardCharsets.US_ASCII));
        content.write(bytes);
        content.write(("\r\n--" + BOUNDARY + "--\r\n").getBytes(StandardCharsets.US_ASCII));
        var request = post(PATH).session(admin).header(VistaPreviaService.REVISION, "0")
                .contentType("multipart/form-data; boundary=" + BOUNDARY).content(content.toByteArray());
        return csrf ? request.cookie(new Cookie(cookies.csrfNombre(), "test")).header("X-XSRF-TOKEN", "test") : request;
    }

    private MockHttpServletRequestBuilder read(MockHttpSession admin, String tail) {
        return get(PATH + "/" + tail).session(admin).header(VistaPreviaService.REVISION, "0");
    }

    private MockHttpSession admin(int id, String role, boolean simulation) {
        var session = new MockHttpSession();
        var vista = simulation ? new VistaPreviaDto(true, true, 1, "Admin", null, "0") : VistaPreviaDto.inactiva(false, "0");
        session.setAttribute("vista", vista);
        when(sessions.validar(session)).thenReturn(new SesionResponse(
                new UsuarioAutenticadoDto(id, "Sintético", "demo@example.test", 1, role, null), now.plusSeconds(3600), false, vista));
        return session;
    }

    static byte[] book(boolean macro, Consumer<XSSFWorkbook> change) throws Exception {
        try (var wb = new XSSFWorkbook(macro ? XSSFWorkbookType.XLSM : XSSFWorkbookType.XLSX);
             var out = new ByteArrayOutputStream()) {
            var summary = wb.createSheet("Resumen");
            var header = summary.createRow(0);
            String[] labels = {"Correlativo físico", "No. de expediente", "Sucursal", "Última gestión", "Demandados"};
            for (int i = 0; i < labels.length; i++) header.createCell(i).setCellValue(labels[i]);
            for (int i = 1; i <= 2; i++) {
                var row = summary.createRow(i);
                row.createCell(0).setCellValue("00" + i);
                row.createCell(1).setCellValue("SINT-" + i);
                row.createCell(2).setCellValue("Sucursal de prueba");
                row.createCell(3).setCellFormula("'Ficha " + i + "'!B2");
                row.createCell(4).setCellValue(i == 1 ? "Persona Uno y Persona Dos" : "Persona Tres");
                var sheet = wb.createSheet("Ficha " + i);
                var line = sheet.createRow(0);
                line.createCell(0).setCellValue("Fecha");
                line.createCell(1).setCellValue("Gestiones");
                var action = sheet.createRow(1);
                action.createCell(0).setCellValue("2020-11-19");
                action.createCell(1).setCellValue("Actuación sintética");
            }
            change.accept(wb);
            wb.write(out);
            return out.toByteArray();
        }
    }
}
