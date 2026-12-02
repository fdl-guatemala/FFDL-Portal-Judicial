package com.ffdl.webjudicial.legacy;

import static com.ffdl.webjudicial.legacy.dto.LegacyPreview.*;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;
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
import com.ffdl.webjudicial.legacy.config.LegacyPreviewConfig;
import com.ffdl.webjudicial.legacy.controller.LegacyPreviewController;
import com.ffdl.webjudicial.legacy.controller.LegacyPreparacionController;
import com.ffdl.webjudicial.legacy.service.*;
import jakarta.servlet.http.Cookie;
import java.io.ByteArrayOutputStream;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import javax.sql.DataSource;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.junit.jupiter.web.SpringJUnitWebConfig;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;
import org.springframework.web.servlet.config.annotation.EnableWebMvc;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.databind.json.JsonMapper;

@SpringJUnitWebConfig(LegacyPreviewTests.MvcConfig.class)
@TestPropertySource(properties = "legacy.preview.enabled=true")
class LegacyPreviewTests {
    private static final String ROOT = "/api/legacy/previews";
    private static final Instant NOW = Instant.parse("2026-11-20T12:00:00Z");
    private static final JsonMapper JSON = JsonMapper.builder().build();

    MockMvc mvc;
    @Autowired WebApplicationContext context;
    @Autowired SesionCookies cookies;
    @MockitoBean SesionService sessions;
    @MockitoBean VistaPreviaService rolePreview;
    @MockitoBean UsuarioSecurityService users;
    @MockitoBean Clock clock;
    @MockitoBean org.springframework.jdbc.core.JdbcTemplate principal;

    @Configuration(proxyBeanMethods = false)
    @EnableWebMvc
    @EnableWebSecurity
    @Import({LegacyPreviewController.class, LegacyPreparacionController.class, LegacyPreviewConfig.class, SecurityConfig.class, SesionConfig.class,
            SecurityErrors.class, SesionCookies.class})
    static class MvcConfig {}

    @BeforeEach
    void configureSessionValidation() {
        when(sessions.monitorContexto(any())).thenAnswer(call -> call.getArgument(0));
        mvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
        when(clock.instant()).thenReturn(NOW);
        when(rolePreview.describir(any(), any())).thenAnswer(call -> call.getArgument(0));
    }

    @Test
    void manualUploadAndPaginatedPreviewUseRealSecurityChainWithoutDatabase() throws Exception {
        assertThat(context.getBeansOfType(DataSource.class)).isEmpty();
        assertThat(context.getBeansOfType(LegacyDirectoryScanner.class)).isEmpty();
        var admin = session(1, "Admin", false);
        var other = session(2, "Admin", false);
        String id = upload(admin);

        mvc.perform(get(ROOT + "/{id}", id).session(admin))
                .andExpect(status().isOk()).andExpect(header().string("Cache-Control", "no-store"))
                .andExpect(jsonPath("$.totalRows").value(5));
        mvc.perform(get(ROOT + "/{id}/operations", id).session(admin)
                        .param("validation", "INVALID").param("block", "AMBIGUOUS_OPERATION")
                        .param("size", "1").param("page", "1"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.total").value(2))
                .andExpect(jsonPath("$.operations[0].rowNumber").value(5))
                .andExpect(jsonPath("$.operations[0].review").value("BLOCKED"));
        mvc.perform(get(ROOT + "/{id}/operations", id).session(admin)
                        .param("validation", "ELIGIBLE"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.size").value(50))
                .andExpect(jsonPath("$.operations[0].fields.cod_opera.original").value(" 001 "))
                .andExpect(jsonPath("$.operations[0].normalizedCodOpera").value("001"))
                .andExpect(jsonPath("$.operations[0].modality").value("UNKNOWN"))
                .andExpect(jsonPath("$.operations[0].review").value("BLOCKED"));
        mvc.perform(get(ROOT + "/{id}/operations", id).session(admin).param("size", "101"))
                .andExpect(status().isBadRequest());
        mvc.perform(get(ROOT + "/{id}/operations", id).session(admin).param("validation", "unrecognized"))
                .andExpect(status().isBadRequest());
        mvc.perform(get(ROOT + "/{id}", id).session(other)).andExpect(status().isNotFound());
        mvc.perform(get(ROOT + "/{id}/operations", id).session(other)).andExpect(status().isNotFound());
        mvc.perform(put(ROOT + "/{id}", id).session(admin).cookie(csrfCookie()).header("X-XSRF-TOKEN", "test"))
                .andExpect(status().isForbidden());
        mvc.perform(post(ROOT + "/{id}/approve", id).session(admin).cookie(csrfCookie()).header("X-XSRF-TOKEN", "test"))
                .andExpect(status().isForbidden());
    }

    @Test
    void blocksAnonymousNonAdminInactiveAndSimulatedAdmin() throws Exception {
        var admin = session(1, "Admin", false);
        String id = upload(admin);
        mvc.perform(get(ROOT + "/{id}", id)).andExpect(status().isUnauthorized());
        mvc.perform(get(ROOT + "/{id}", id).session(session(3, "Asesor legal", false)))
                .andExpect(status().isNotFound());
        mvc.perform(get(ROOT + "/{id}", id).session(session(1, "Admin", true)))
                .andExpect(status().isForbidden());
        var inactive = new MockHttpSession();
        when(sessions.validar(inactive)).thenThrow(new BadCredentialsException("Sesión inválida"));
        mvc.perform(get(ROOT + "/{id}", id).session(inactive)).andExpect(status().isUnauthorized());
        mvc.perform(multipart(ROOT).file(file(workbook())).session(admin)).andExpect(status().isForbidden());
    }

    @Test
    void carteraHttpResuelveSucursalDelEditorYExigeCsrfYContextoReal() throws Exception {
        when(principal.queryForList(org.mockito.ArgumentMatchers.anyString(),
                org.mockito.ArgumentMatchers.eq(Integer.class), org.mockito.ArgumentMatchers.anyInt())).thenReturn(List.of(7));
        for (String rol : List.of("Admin", "Asistente", "Asesor legal")) {
            var sesion = session(20,rol,false);
            var usuario = new UsuarioAutenticadoDto(20,"Sintético","s@example.test",1,rol,7);
            when(sessions.validar(sesion)).thenReturn(new SesionResponse(usuario,NOW.plusSeconds(3600),false));
            byte[] bytes;
            try(var wb=new XSSFWorkbook();var out=new ByteArrayOutputStream()) {
                var sheet=wb.createSheet(); var head=sheet.createRow(0);var row=sheet.createRow(1);
                var columnas=List.of("cod_opera","des_client","cap_vencid","ga_enmora","ga_vencido","int_morato");
                for(int c=0;c<columnas.size();c++) {
                    head.createCell(c).setCellValue(columnas.get(c));
                    row.createCell(c).setCellValue(c==0?"0001":c==1?"Sintético":"0");
                }
                wb.write(out);bytes=out.toByteArray();
            }
            mvc.perform(multipart(ROOT).file(file(bytes)).session(sesion).param("fuente","CARTERA"))
                    .andExpect(status().isForbidden());
            var captura=mvc.perform(multipart(ROOT).file(file(bytes)).session(sesion).param("fuente","CARTERA")
                    .param("sucursalId","7").cookie(csrfCookie()).header("X-XSRF-TOKEN","test"))
                    .andExpect(status().isCreated()).andExpect(jsonPath("$.sucursalId").value(7))
                    .andExpect(jsonPath("$.fuente").value("CARTERA")).andReturn();
            String id=JSON.readTree(captura.getResponse().getContentAsString()).path("id").asString();
            mvc.perform(get(ROOT+"/{id}/operations",id).session(sesion))
                    .andExpect(status().isOk()).andExpect(jsonPath("$.operations[0].fields.ga_enmora.value").value("0"))
                    .andExpect(jsonPath("$.operations[0].fields.en_ejecuc").doesNotExist());
            if (!rol.equals("Admin")) {
                mvc.perform(multipart(ROOT).file(file(bytes)).session(sesion).param("fuente","CARTERA")
                        .param("sucursalId","8").cookie(csrfCookie()).header("X-XSRF-TOKEN","test"))
                        .andExpect(status().isForbidden());
                mvc.perform(multipart(ROOT).file(file(bytes)).session(sesion)
                        .cookie(csrfCookie()).header("X-XSRF-TOKEN","test")).andExpect(status().isForbidden());
                when(sessions.validar(sesion)).thenReturn(new SesionResponse(
                        new UsuarioAutenticadoDto(20,"Sintético","s@example.test",1,rol,8),NOW.plusSeconds(3600),false));
                mvc.perform(get(ROOT+"/{id}",id).session(sesion)).andExpect(status().isForbidden());
            }
        }
        mvc.perform(multipart(ROOT).file(file(workbook())).session(session(1,"Admin",true))
                .param("fuente","CARTERA").param("sucursalId","7").cookie(csrfCookie()).header("X-XSRF-TOKEN","test"))
                .andExpect(status().isForbidden());
    }

    @Test
    void detailedAnalysisKeepsCountsAndDistinguishesValuesAndIncidents() throws Exception {
        byte[] bytes = workbook();
        var reader = new LegacyExcelReader(new LegacyValidator(true));
        assertThat(reader.analyze(bytes).report()).isEqualTo(reader.read(bytes));
        var service = new LegacyPreviewService(reader, new LegacyPreviewStore(clock, 1, 100_000));
        var summary = service.create(1, file(bytes));
        assertThat(List.of(summary.eligible(), summary.excluded(), summary.invalid())).containsExactly(1, 1, 3);

        var rows = service.operations(1, summary.id(), 0, 50, null, null, null).operations();
        var first = rows.getFirst();
        assertThat(first.fields().get("codcre_mig").presence()).isEqualTo(Presence.COLUMN_ABSENT);
        assertThat(first.fields().get("cap_mora").presence()).isEqualTo(Presence.EXPLICIT_ZERO);
        assertThat(first.fields().get("cap_vencid").presence()).isEqualTo(Presence.EMPTY_CELL);
        assertThat(first.fields().get("fch_ultpag").value()).isEqualTo("2026-11-20");
        assertThat(first.reconciliation()).isEqualTo(new Reconciliation(ReconciliationStatus.WITHIN_TOLERANCE, "0.01"));
        assertThat(first.issues()).anyMatch(issue -> issue.code().equals("FINANCIAL_TOTAL_DIFFERENCE"));
        assertThat(rows.get(1).validation()).isEqualTo(Validation.EXCLUDED);
        assertThat(rows.get(1).reconciliation().status()).isEqualTo(ReconciliationStatus.OUTSIDE_TOLERANCE);
        assertThat(rows.get(2).normalizedCodOpera()).isEqualTo("123");
        assertThat(rows.get(2).blockingReasons()).contains(Block.AMBIGUOUS_OPERATION);
        assertThat(rows.getLast().fields().get("fch_ultpag").presence()).isEqualTo(Presence.INVALID);
        assertThat(rows.getLast().fields().get("cap_mora").presence()).isEqualTo(Presence.INVALID);
        assertThat(rows.getLast().reconciliation().status()).isEqualTo(ReconciliationStatus.NOT_EVALUABLE);
    }

    @Test
    void validatesUploadAndExhaustionAndReleasesExpiredCapacity() throws Exception {
        var reader = new LegacyExcelReader(new LegacyValidator());
        var store = new LegacyPreviewStore(clock, 1, 100_000);
        var service = new LegacyPreviewService(reader, store);
        assertThatThrownBy(() -> service.create(1, file(new byte[LegacyPreviewService.MAX_UPLOAD + 1])))
                .isInstanceOfSatisfying(ResponseStatusException.class, ex -> assertThat(ex.getStatusCode().value()).isEqualTo(413));
        var file = file(workbook());
        var summary = service.create(1, file);
        assertThat(summary.expiresAt()).isEqualTo(NOW.plusSeconds(1800));
        assertThatThrownBy(() -> service.create(1, file)).isInstanceOfSatisfying(ResponseStatusException.class,
                ex -> assertThat(ex.getStatusCode().value()).isEqualTo(503));
        var tiny = new LegacyPreviewService(reader, new LegacyPreviewStore(clock, 8, 512));
        assertThatThrownBy(() -> tiny.create(1, file)).isInstanceOfSatisfying(ResponseStatusException.class,
                ex -> assertThat(ex.getStatusCode().value()).isEqualTo(503));
        when(clock.instant()).thenReturn(summary.expiresAt());
        store.expire();
        assertThatThrownBy(() -> service.summary(1, summary.id())).isInstanceOfSatisfying(ResponseStatusException.class,
                ex -> assertThat(ex.getStatusCode().value()).isEqualTo(404));
        assertThat(service.create(2, file).id()).isNotEqualTo(summary.id());
    }

    @Test
    void previewIsAbsentWhenDisabledByDefault() {
        new ApplicationContextRunner().withUserConfiguration(LegacyPreviewConfig.class, LegacyPreviewController.class)
                .run(ctx -> {
                    assertThat(ctx).doesNotHaveBean(LegacyPreviewController.class);
                    assertThat(ctx).doesNotHaveBean(LegacyPreviewStore.class);
                });
    }

    @Test
    void vistaPreviaActivaNoHabilitaPreparaciones() throws Exception {
        var admin = session(1, "Admin", false);
        upload(admin);
        mvc.perform(get(LegacyPreparacionController.RUTA).session(admin)).andExpect(status().isNotFound());
        mvc.perform(post(LegacyPreparacionController.RUTA).session(admin)
                        .cookie(csrfCookie()).header("X-XSRF-TOKEN", "test").contentType("application/json")
                        .content("{}")).andExpect(status().isNotFound());
    }

    private String upload(MockHttpSession admin) throws Exception {
        var result = mvc.perform(multipart(ROOT).file(file(workbook())).session(admin)
                        .cookie(csrfCookie()).header("X-XSRF-TOKEN", "test"))
                .andExpect(status().isCreated()).andExpect(header().string("Cache-Control", "no-store"))
                .andExpect(jsonPath("$.eligible").value(1)).andExpect(jsonPath("$.excluded").value(1))
                .andExpect(jsonPath("$.invalid").value(3)).andReturn();
        return JSON.readTree(result.getResponse().getContentAsString()).path("id").asString();
    }

    private Cookie csrfCookie() {
        return new Cookie(cookies.csrfNombre(), "test");
    }

    private MockHttpSession session(int id, String role, boolean simulated) {
        var session = new MockHttpSession();
        var user = new UsuarioAutenticadoDto(id, "Prueba", "prueba@example.invalid", 1, role, null);
        var preview = simulated ? new VistaPreviaDto(true, true, 1, "Admin", null, "simulated")
                : VistaPreviaDto.inactiva(false, "0");
        when(sessions.validar(session)).thenReturn(new SesionResponse(user, NOW.plusSeconds(3600), false, preview));
        return session;
    }

    private MockMultipartFile file(byte[] bytes) {
        return new MockMultipartFile("file", "sintetico.xlsx", "application/octet-stream", bytes);
    }

    private byte[] workbook() throws Exception {
        var columns = LegacyValidator.COLUMNS.stream().filter(column -> !column.equals("codcre_mig")).toList();
        var values = List.of(
                Map.of("cod_opera", " 001 ", "en_ejecuc", "V", "cap_mora", "0.00", "int_mora", "1,10",
                        "mor_actual", "2", "total_mora", "3.11", "fch_ultpag", "11/20/2026"),
                Map.of("cod_opera", "002", "en_ejecuc", "F", "cap_mora", "0", "int_mora", "1",
                        "mor_actual", "2", "total_mora", "3.02"),
                Map.of("cod_opera", "123", "en_ejecuc", "V"),
                Map.of("cod_opera", "123", "en_ejecuc", "F"),
                Map.of("cod_opera", "999", "en_ejecuc", "V", "cap_mora", "mal", "fch_ultpag", "2/30/2026"));
        try (var workbook = new XSSFWorkbook(); var output = new ByteArrayOutputStream()) {
            var sheet = workbook.createSheet();
            var header = sheet.createRow(0);
            for (int col = 0; col < columns.size(); col++) header.createCell(col).setCellValue(columns.get(col));
            for (int index = 0; index < values.size(); index++) {
                var row = sheet.createRow(index + 1);
                for (int col = 0; col < columns.size(); col++) {
                    String value = values.get(index).get(columns.get(col));
                    if (value != null) row.createCell(col).setCellValue(value);
                }
            }
            sheet.getRow(3).getCell(columns.indexOf("cod_opera")).setCellValue(123);
            workbook.write(output);
            return output.toByteArray();
        }
    }
}
