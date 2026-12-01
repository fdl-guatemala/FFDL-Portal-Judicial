package com.ffdl.webjudicial.legacy;

import com.ffdl.webjudicial.legacy.config.*;
import com.ffdl.webjudicial.legacy.service.*;
import java.io.ByteArrayOutputStream;
import java.nio.file.*;
import java.time.*;
import java.util.*;
import java.util.concurrent.atomic.AtomicReference;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import static org.assertj.core.api.Assertions.*;

class LegacyImportTests {
    private static final List<String> CARTERA = List.of("cod_opera", "des_client",
            "cap_vencid", "ga_enmora", "ga_vencido", "int_morato");

    @TempDir Path directory;
    private final LegacyExcelReader reader = new LegacyExcelReader(new LegacyValidator());
    private Map<String, String> row(String code, String flag) {
        var row = new HashMap<String, String>();
        for (String column : LegacyValidator.COLUMNS) row.put(column, "");
        row.put("cod_opera", "OP-" + code);
        row.put("codcre_mig", code);
        row.put("en_ejecuc", flag);
        for (String column : LegacyValidator.AMOUNTS) row.put(column, "0");
        row.put("fch_evento", "2024-02-29");
        row.put("fch_ultpag", "2026-11-17");
        return row;
    }
    private byte[] excel(List<String> columns, List<Map<String, String>> rows) throws Exception {
        try (var workbook = new XSSFWorkbook(); var out = new ByteArrayOutputStream()) {
            var sheet = workbook.createSheet("Exportacion");
            var header = sheet.createRow(0);
            for (int c = 0; c < columns.size(); c++) header.createCell(c).setCellValue(columns.get(c));
            for (int r = 0; r < rows.size(); r++) {
                var record = sheet.createRow(r + 1);
                for (int c = 0; c < columns.size(); c++) {
                    String value = rows.get(r).get(columns.get(c).strip().toLowerCase(Locale.ROOT));
                    if (value != null) record.createCell(c).setCellValue(value);
                }
            }
            workbook.write(out);
            return out.toByteArray();
        }
    }
    private byte[] excel(Map<String, String> row) throws Exception {
        return excel(LegacyValidator.COLUMNS, List.of(row));
    }
    @Test void clasificaVFConEspaciosYRechazaValoresDesconocidos() throws Exception {
        var report = reader.read(excel(LegacyValidator.COLUMNS,
                List.of(row("001", " V "), row("002", "F"), row("003", "v"), row("004", ""))));
        assertThat(report.totalRows()).isEqualTo(4);
        assertThat(report.eligible()).isEqualTo(1);
        assertThat(report.excluded()).isEqualTo(1);
        assertThat(report.invalid()).isEqualTo(2);
        assertThat(report.issues()).extracting("code").contains("EXECUTION_FLAG_INVALID");
    }
    @Test void columnasPorNombreSinDependerDePosicion() throws Exception {
        var columns = new ArrayList<>(LegacyValidator.COLUMNS);
        Collections.reverse(columns);
        columns.replaceAll(c -> " " + c.toUpperCase(Locale.ROOT) + " ");
        var report = reader.read(excel(columns, List.of(row("001", "V"))));
        assertThat(report.eligible()).isEqualTo(1);
        assertThat(report.issues()).isEmpty();
    }
    @Test void faltantesEImportesNulosNoSeConviertenEnCero() throws Exception {
        var valid = row("001", "V");
        var missing = row("002", "V"); missing.remove("cap_mora");
        var report = reader.read(excel(LegacyValidator.COLUMNS, List.of(valid, missing)));
        assertThat(report.eligible()).isEqualTo(2);
        assertThat(report.warnings()).isEqualTo(1);
        assertThat(report.issues()).singleElement().satisfies(issue -> {
            assertThat(issue.row()).isEqualTo(3);
            assertThat(issue.column()).isEqualTo("cap_mora");
            assertThat(issue.code()).isEqualTo("AMOUNT_MISSING");
        });
        valid.put("codcre_mig", " ");
        assertThat(reader.read(excel(valid)).invalid()).isZero();
    }
    @Test void duplicadosInvalidanTodasLasFilasSinElegirUnGanador() throws Exception {
        var report = reader.read(excel(LegacyValidator.COLUMNS, List.of(row("001", "V"), row("001", "F"))));
        assertThat(report.invalid()).isEqualTo(2);
        assertThat(report.eligible()).isZero();
        assertThat(report.excluded()).isZero();
        var other = row("002", "V"); other.put("cod_opera", " op-001 ");
        assertThat(reader.read(excel(LegacyValidator.COLUMNS, List.of(row("001", "V"), other))).invalid()).isEqualTo(2);
    }
    @Test void importesInvalidosNoSeNormalizanYFechasSonEstrictas() throws Exception {
        for (String value : List.of("abc", "1,234.50", "NaN", "1e3", "1,2,3")) {
            var row = row("001", "V"); row.put("cap_mora", value);
            assertThat(reader.read(excel(row)).issues()).extracting("code").contains("AMOUNT_INVALID");
        }
        for (String value : List.of("2025-02-29", "17/11/2026", "0000-01-01", "2026-11-17T10:00")) {
            var row = row("001", "V"); row.put("fch_evento", value);
            assertThat(reader.read(excel(row)).invalid()).isEqualTo(1);
        }
    }
    @Test void archivosCorruptosVaciosIncompletosYEncabezadosDuplicados() throws Exception {
        assertThat(reader.read(new byte[0]).fileValid()).isFalse();
        assertThat(reader.read(new byte[]{1, 2, 3}).issues()).extracting("code").contains("CORRUPT_OR_UNSUPPORTED_XLSX");
        byte[] original = excel(row("001", "V"));
        assertThat(reader.read(Arrays.copyOf(original, original.length / 2)).fileValid()).isFalse();
        assertThat(reader.read(excel(List.of("en_ejecuc"), List.of(row("001", "V")))).issues())
                .extracting("code").contains("COLUMN_MISSING");
        assertThat(reader.read(excel(List.of("en_ejecuc", " EN_EJECUC "), List.of())).issues())
                .extracting("code").contains("DUPLICATE_HEADER");
        assertThat(reader.read(excel(LegacyValidator.COLUMNS, List.of())).issues()).extracting("code").contains("NO_DATA_ROWS");
    }
    @Test void formulasErroresBooleanosYTiposNumericosDeCodigoSeRechazan() throws Exception {
        for (String column : List.of("cap_mora", "codcre_mig", "fch_evento")) {
            try (var workbook = new XSSFWorkbook(new java.io.ByteArrayInputStream(excel(row("001", "V"))));
                 var out = new ByteArrayOutputStream()) {
                workbook.getSheetAt(0).getRow(1).getCell(LegacyValidator.COLUMNS.indexOf(column)).setCellFormula("1+1");
                workbook.write(out);
                assertThat(reader.read(out.toByteArray()).invalid()).isEqualTo(1);
            }
        }
        try (var workbook = new XSSFWorkbook(new java.io.ByteArrayInputStream(excel(row("001", "V"))));
             var out = new ByteArrayOutputStream()) {
            workbook.getSheetAt(0).getRow(1).getCell(LegacyValidator.COLUMNS.indexOf("codcre_mig")).setCellValue(123);
            workbook.write(out);
            assertThat(reader.read(out.toByteArray()).invalid()).isEqualTo(1);
        }
    }
    @Test void fechasExcelYMontosNumericosConservanCero() throws Exception {
        try (var workbook = new XSSFWorkbook(new java.io.ByteArrayInputStream(excel(row("001", "V"))));
             var out = new ByteArrayOutputStream()) {
            var sheet = workbook.getSheetAt(0);
            sheet.getRow(1).getCell(LegacyValidator.COLUMNS.indexOf("cap_mora")).setCellValue(0);
            var date = sheet.getRow(1).getCell(LegacyValidator.COLUMNS.indexOf("fch_evento"));
            date.setCellValue(LocalDate.of(2024, 2, 29));
            var style = workbook.createCellStyle();
            style.setDataFormat(workbook.createDataFormat().getFormat("yyyy-mm-dd")); date.setCellStyle(style);
            workbook.write(out);
            assertThat(reader.read(out.toByteArray()).issues()).isEmpty();
        }
    }
    private LegacyImportProperties properties(boolean enabled) {
        return new LegacyImportProperties(enabled, true, directory.toString(), Duration.ofSeconds(1), Duration.ofSeconds(2));
    }
    @Test void sondeoEsperaEstabilidadReprocesaSoloSiCambiaYSinEscrituras() throws Exception {
        Path file = directory.resolve("exportacion.xlsx");
        byte[] original = excel(row("001", "V")); Files.write(file, original);
        var now = new AtomicReference<>(Instant.now().plusSeconds(30));
        Clock clock = new Clock() {
            public ZoneId getZone() { return ZoneOffset.UTC; }
            public Clock withZone(ZoneId zone) { return this; }
            public Instant instant() { return now.get(); }
        };
        var scanner = new LegacyDirectoryScanner(properties(true), reader, clock);
        scanner.scan(); assertThat(scanner.lastReports()).isEmpty();
        now.updateAndGet(t -> t.plusSeconds(1)); scanner.scan(); assertThat(scanner.lastReports()).isEmpty();
        now.updateAndGet(t -> t.plusSeconds(2)); scanner.scan();
        assertThat(scanner.lastReports()).singleElement().satisfies(r -> assertThat(r.eligible()).isEqualTo(1));
        scanner.scan(); assertThat(scanner.lastReports()).isEmpty();
        assertThat(Files.readAllBytes(file)).isEqualTo(original);
        try (var stream = Files.list(directory)) { assertThat(stream.count()).isEqualTo(1L); }
        Files.write(file, excel(row("002", "F")));
        scanner.scan(); assertThat(scanner.lastReports()).isEmpty();
        now.updateAndGet(t -> t.plusSeconds(3)); scanner.scan();
        assertThat(scanner.lastReports()).singleElement().satisfies(r -> assertThat(r.excluded()).isEqualTo(1));
    }
    @Test void desactivadoNoLeeLaCarpetaNiCreaBeansYRechazaModoEscritura() throws Exception {
        Files.write(directory.resolve("corrupto.xlsx"), new byte[]{1});
        var scanner = new LegacyDirectoryScanner(properties(false), reader);
        scanner.scan(); assertThat(scanner.lastReports()).isEmpty();
        new ApplicationContextRunner().withUserConfiguration(LegacyImportConfig.class).run(context -> {
            assertThat(context).doesNotHaveBean(LegacyExcelReader.class);
            assertThat(context).doesNotHaveBean(LegacyDirectoryScanner.class);
        });
        new ApplicationContextRunner().withUserConfiguration(LegacyImportConfig.class)
                .withPropertyValues("legacy.import.enabled=true", "legacy.import.dry-run=false", "legacy.import.directory=" + directory)
                .run(context -> assertThat(context).hasFailed());
    }
    @Test void moduloActivoArrancaSinJPADataSourceNiServiciosJudiciales() {
        new ApplicationContextRunner().withUserConfiguration(LegacyImportConfig.class)
                .withPropertyValues("legacy.import.enabled=true", "legacy.import.directory=" + directory,
                        "legacy.import.poll-interval=1h")
                .run(context -> {
                    assertThat(context).hasNotFailed().hasSingleBean(LegacyExcelReader.class)
                            .hasSingleBean(LegacyDirectoryScanner.class);
                    assertThat(context).doesNotHaveBean(javax.sql.DataSource.class);
                    assertThat(context).doesNotHaveBean(jakarta.persistence.EntityManagerFactory.class);
                    assertThat(context).doesNotHaveBean(com.ffdl.webjudicial.casos.repository.CasoRepository.class);
                    assertThat(context.getBean(LegacyImportProperties.class).dryRun()).isTrue();
                });
    }
    @Test void copiasEnCursoTemporalesYFormatosInesperados() throws Exception {
        Files.write(directory.resolve("~$temporal.xlsx"), excel(row("001", "V")));
        Files.write(directory.resolve("archivo.xls"), new byte[]{1});
        var scanner = new LegacyDirectoryScanner(properties(true), reader);
        scanner.scan(); scanner.scan(); assertThat(scanner.lastReports()).isEmpty();
        try (var workbook = new XSSFWorkbook(new java.io.ByteArrayInputStream(excel(row("001", "V"))));
             var out = new ByteArrayOutputStream()) {
            workbook.createSheet("Otra hoja"); workbook.write(out);
            assertThat(reader.read(out.toByteArray()).issues()).extracting("code").contains("EXPECTED_ONE_SHEET");
        }
    }
    @Test void reportesNoContienenDatosPersonalesYErroresDeUnaFilaNoOcultanLasDemas() throws Exception {
        var invalid = row("002", "F");
        invalid.put("des_client", "PERSONA SINTETICA CONFIDENCIAL"); invalid.put("cap_mora", "PRIVADO");
        var report = reader.read(excel(LegacyValidator.COLUMNS, List.of(row("001", "V"), invalid)));
        assertThat(report.eligible()).isEqualTo(1);
        assertThat(report.invalid()).isEqualTo(1);
        assertThat(report.toString()).doesNotContain("PERSONA", "PRIVADO", "OP-002");
    }
    @Test void rechazaBooleanosErroresCeldasCombinadasYDatosSinEncabezado() throws Exception {
        for (int kind = 0; kind < 4; kind++) {
            try (var workbook = new XSSFWorkbook(new java.io.ByteArrayInputStream(excel(row("001", "V"))));
                 var out = new ByteArrayOutputStream()) {
                var sheet = workbook.getSheetAt(0);
                var cell = sheet.getRow(1).getCell(LegacyValidator.COLUMNS.indexOf("cap_mora"));
                switch (kind) {
                    case 0 -> cell.setCellValue(true);
                    case 1 -> cell.setCellErrorValue(org.apache.poi.ss.usermodel.FormulaError.VALUE.getCode());
                    case 2 -> sheet.addMergedRegion(new org.apache.poi.ss.util.CellRangeAddress(2, 2, 0, 1));
                    default -> sheet.getRow(1).createCell(25).setCellValue("sin cabecera");
                }
                workbook.write(out);
                var report = reader.read(out.toByteArray());
                assertThat(!report.fileValid() || report.invalid() == 1).isTrue();
            }
        }
    }
    @Test void fechas1904DiaFicticioYFraccionesHorarias() throws Exception {
        for (int kind = 0; kind < 3; kind++) {
            try (var workbook = new XSSFWorkbook(new java.io.ByteArrayInputStream(excel(row("001", "V"))));
                 var out = new ByteArrayOutputStream()) {
                if (kind == 0) workbook.getCTWorkbook().getWorkbookPr().setDate1904(true);
                var cell = workbook.getSheetAt(0).getRow(1).getCell(LegacyValidator.COLUMNS.indexOf("fch_evento"));
                cell.setCellValue(kind == 2 ? 61.5 : 60);
                var style = workbook.createCellStyle();
                style.setDataFormat(workbook.createDataFormat().getFormat("yyyy-mm-dd")); cell.setCellStyle(style);
                workbook.write(out);
                assertThat(reader.read(out.toByteArray()).invalid()).isEqualTo(kind == 0 ? 0 : 1);
            }
        }
    }
    @Test void limitesDeArchivoYFilas() throws Exception {
        assertThat(reader.read(new byte[LegacyExcelReader.MAX_BYTES + 1]).issues()).extracting("code").contains("FILE_TOO_LARGE");
        try (var workbook = new XSSFWorkbook(new java.io.ByteArrayInputStream(excel(row("001", "V"))));
             var out = new ByteArrayOutputStream()) {
            workbook.getSheetAt(0).createRow(LegacyExcelReader.MAX_ROWS + 1).createCell(0).setCellValue("extra");
            workbook.write(out);
            assertThat(reader.read(out.toByteArray()).issues()).extracting("code").contains("TOO_MANY_ROWS");
        }
    }
    @Test void cambiosDuranteLaVentanaReinicianLaEsperaYElOriginalCorruptoSeConserva() throws Exception {
        Path file = directory.resolve("copia.xlsx");
        Files.write(file, new byte[]{1});
        var now = new AtomicReference<>(Instant.now().plusSeconds(30));
        Clock clock = new Clock() {
            public ZoneId getZone() { return ZoneOffset.UTC; }
            public Clock withZone(ZoneId zone) { return this; }
            public Instant instant() { return now.get(); }
        };
        var scanner = new LegacyDirectoryScanner(properties(true), reader, clock);
        scanner.scan();
        now.updateAndGet(t -> t.plusSeconds(3)); Files.write(file, new byte[]{1, 2});
        scanner.scan(); assertThat(scanner.lastReports()).isEmpty();
        now.updateAndGet(t -> t.plusSeconds(1)); scanner.scan(); assertThat(scanner.lastReports()).isEmpty();
        now.updateAndGet(t -> t.plusSeconds(2)); scanner.scan();
        assertThat(scanner.lastReports()).singleElement().satisfies(r -> assertThat(r.fileValid()).isFalse());
        assertThat(Files.readAllBytes(file)).containsExactly((byte) 1, (byte) 2);
        scanner.scan(); assertThat(scanner.lastReports()).isEmpty();
    }
    @Test void entrega11CuatroVUnFYFormatosConfirmados() throws Exception {
        var rows = new ArrayList<Map<String,String>>();
        for (int n = 0; n < 5; n++) {
            var row = row("N"+n, n == 4 ? "F" : " V ");
            row.put("codcre_mig", "");
            row.put("fch_ultpag", n == 0 ? " - - " : n == 1 ? " / / " : "2/29/2024");
            row.put("fch_evento", "11/17/2026");
            row.put("cap_mora", "100,12345678901234567890");
            row.put("int_mora", "2,5"); row.put("mor_actual", "0,00");
            row.put("total_mora", "102,62345678901234567890");
            row.put("cap_vencid", "99999"); // Nunca se vuelve a sumar.
            rows.add(row);
        }
        var totalsReader = new LegacyExcelReader(new LegacyValidator(true));
        var report = totalsReader.read(excel(LegacyValidator.COLUMNS, rows));
        assertThat(report.eligible()).isEqualTo(4); assertThat(report.excluded()).isEqualTo(1);
        assertThat(report.invalid()).isZero();
        assertThat(report.issues()).extracting("code").contains("DATE_MISSING").doesNotContain("FINANCIAL_TOTAL_DIFFERENCE");
        assertThat(LegacyValidator.amount("100,12345678901234567890").toPlainString()).isEqualTo("100.12345678901234567890");
        rows.get(0).put("total_mora", "0");
        byte[] bytes = excel(LegacyValidator.COLUMNS, rows);
        assertThat(totalsReader.read(bytes).issues()).filteredOn(i -> i.code().equals("FINANCIAL_TOTAL_DIFFERENCE"))
                .singleElement().satisfies(i -> assertThat(i.severity()).isEqualTo(com.ffdl.webjudicial.legacy.dto.LegacyReport.Severity.WARNING));
        assertThat(totalsReader.read(bytes).invalid()).isZero();
        assertThat(reader.read(bytes).issues()).extracting("code").doesNotContain("FINANCIAL_TOTAL_DIFFERENCE");
        var columns = new ArrayList<>(LegacyValidator.COLUMNS); columns.remove("codcre_mig");
        assertThat(reader.read(excel(columns, rows)).eligible()).isEqualTo(4);
        rows.get(0).put("cod_opera", ""); rows.get(0).put("codcre_mig", "NO-SUSTITUYE");
        assertThat(reader.read(excel(LegacyValidator.COLUMNS, rows)).invalid()).isEqualTo(1);
    }
    @Test void numerosDeOperacionExactosAmbiguosYDuplicadosConTexto() throws Exception {
        for (double value : new double[]{0, 123456789012345d, 1.5, 1234567890123456d}) {
            try (var wb = new XSSFWorkbook(new java.io.ByteArrayInputStream(excel(row("001", "V")))); var out = new ByteArrayOutputStream()) {
                wb.getSheetAt(0).getRow(1).getCell(3).setCellValue(value); wb.write(out);
                assertThat(reader.read(out.toByteArray()).invalid()).isEqualTo(value == 0 || value == 123456789012345d ? 0 : 1);
            }
        }
        var a = row("001", "V"); var b = row("002", "V"); b.put("cod_opera", "123");
        try (var wb = new XSSFWorkbook(new java.io.ByteArrayInputStream(excel(LegacyValidator.COLUMNS, List.of(a,b)))); var out = new ByteArrayOutputStream()) {
            wb.getSheetAt(0).getRow(1).getCell(3).setCellValue(123); wb.write(out);
            assertThat(reader.read(out.toByteArray()).invalid()).isEqualTo(2);
        }
        try (var wb = new XSSFWorkbook(new java.io.ByteArrayInputStream(excel(a))); var out = new ByteArrayOutputStream()) {
            var cell = wb.getSheetAt(0).getRow(1).getCell(3); cell.setCellValue(123);
            var style = wb.createCellStyle(); style.setDataFormat(wb.createDataFormat().getFormat("000000")); cell.setCellStyle(style);
            wb.write(out); assertThat(reader.read(out.toByteArray()).invalid()).isEqualTo(1);
        }
    }
    @Test void precisionDecimalOriginalYTotalConDatoAusente() throws Exception {
        var row = row("001", "V"); row.put("cap_mora", "0.12345678901234567890");
        row.put("total_mora", "0.12345678901234567890");
        var totalsReader = new LegacyExcelReader(new LegacyValidator(true));
        try (var wb = new XSSFWorkbook(new java.io.ByteArrayInputStream(excel(row))); var out = new ByteArrayOutputStream()) {
            var cell = wb.getSheetAt(0).getRow(1).getCell(LegacyValidator.COLUMNS.indexOf("cap_mora"));
            cell.setCellValue(0.1); cell.getCTCell().setV("0.12345678901234567890");
            wb.write(out);
            assertThat(totalsReader.read(out.toByteArray()).issues()).isEmpty();
        }
        row.put("cap_mora", ""); row.put("total_mora", "999");
        assertThat(totalsReader.read(excel(row)).issues()).extracting("code")
                .contains("AMOUNT_MISSING").doesNotContain("FINANCIAL_TOTAL_DIFFERENCE");
        row.put("cap_mora", "no es importe");
        assertThat(totalsReader.read(excel(row)).issues()).extracting("code")
                .contains("AMOUNT_INVALID").doesNotContain("FINANCIAL_TOTAL_DIFFERENCE");
    }

    @Test void carteraLeeSoloLosCamposAutorizadosConImportesOriginalesIndependientes() throws Exception {
        var columns = List.of("ga_vencido", "des_cliente", "cod_opera", "cap_vencid",
                "int_morato", "ga_enmora", "cod_regist", "en_ejecuc");
        byte[] bytes = excel(columns, List.of(Map.of("cod_opera", " 00123 ", "des_cliente", " Nombre de prueba ",
                "cap_vencid", "10,20", "ga_enmora", "3,40", "ga_vencido", "5.60",
                "int_morato", "0", "cod_regist", "99", "en_ejecuc", "F")));
        try (var wb = new XSSFWorkbook(new java.io.ByteArrayInputStream(bytes)); var out = new ByteArrayOutputStream()) {
            var cell = wb.getSheetAt(0).getRow(1).getCell(0);
            cell.setCellValue(5.6);
            cell.getCTCell().setV("5.6000000000000001");
            wb.write(out);
            bytes = out.toByteArray();
        }
        var result = new LegacyExcelReader(new LegacyValidator(true)).analyzeCartera(bytes);
        assertThat(result.report().eligible()).isOne();
        assertThat(result.report().excluded()).isZero();
        assertThat(result.report().issues()).extracting("code").containsExactly("UNKNOWN_COLUMN", "UNKNOWN_COLUMN");
        assertThat(result.rows()).singleElement().satisfies(row -> {
            assertThat(row.record().values()).containsExactlyInAnyOrderEntriesOf(Map.of(
                    "cod_opera", "00123", "des_client", "Nombre de prueba", "cap_vencid", "10,20",
                    "ga_enmora", "3,40", "ga_vencido", "5.6000000000000001", "int_morato", "0"));
            assertThat(row.originals()).containsExactlyInAnyOrderEntriesOf(Map.of(
                    "cod_opera", " 00123 ", "des_client", " Nombre de prueba ", "cap_vencid", "10,20",
                    "ga_enmora", "3,40", "ga_vencido", "5.6000000000000001", "int_morato", "0"));
        });
        assertThat(reader.analyze(bytes).report().fileValid()).isFalse();
    }

    @Test void carteraBloqueaTodasLasFilasRepetidasYConservaCerosIniciales() throws Exception {
        byte[] bytes = excel(CARTERA, List.of(Map.of("cod_opera", "123"), Map.of("cod_opera", " 123 "),
                Map.of("cod_opera", "00123")));
        try (var wb = new XSSFWorkbook(new java.io.ByteArrayInputStream(bytes)); var out = new ByteArrayOutputStream()) {
            wb.getSheetAt(0).getRow(1).getCell(0).setCellValue(123);
            wb.write(out);
            bytes = out.toByteArray();
        }
        var result = reader.analyzeCartera(bytes);
        assertThat(result.report().invalid()).isEqualTo(2);
        assertThat(result.report().eligible()).isOne();
        assertThat(result.rows()).hasSize(3);
        assertThat(result.report().issues()).filteredOn(issue -> issue.code().equals("DUPLICATE_OR_AMBIGUOUS_CODE"))
                .extracting("row").containsExactlyInAnyOrder(2, 3);
    }

    @Test void carteraContrastaAliasesDelNombreYNoConvierteAusenciasEnCero() throws Exception {
        var columns = new ArrayList<>(CARTERA);
        columns.add("des_cliente");
        var result = reader.analyzeCartera(excel(columns, List.of(
                Map.of("cod_opera", "1", "des_client", "Primero", "des_cliente", "Otro", "ga_enmora", "0"),
                Map.of("cod_opera", "2", "des_client", " Igual ", "des_cliente", "Igual"),
                Map.of("cod_opera", "3", "des_cliente", " Alternativo "))));
        assertThat(result.report().invalid()).isOne();
        assertThat(result.report().eligible()).isEqualTo(2);
        assertThat(result.report().issues()).filteredOn(issue -> issue.code().equals("CONFLICTING_CUSTOMER_NAME"))
                .extracting("row").containsExactly(2);
        assertThat(result.rows().get(0).record().values()).containsEntry("ga_enmora", "0")
                .containsEntry("ga_vencido", "");
        assertThat(result.rows().get(2).originals()).containsEntry("des_client", " Alternativo ");
    }

    @Test void carteraRechazaEncabezadosIncompletosYTiposInvalidos() throws Exception {
        var missing = new ArrayList<>(CARTERA);
        missing.remove("int_morato");
        var incomplete = reader.analyzeCartera(excel(missing, List.of(Map.of("cod_opera", "1"))));
        assertThat(incomplete.rows()).isEmpty();
        assertThat(incomplete.report().issues()).singleElement()
                .satisfies(issue -> assertThat(issue.column()).isEqualTo("int_morato"));

        try (var wb = new XSSFWorkbook(new java.io.ByteArrayInputStream(excel(CARTERA, List.of(Map.of(
                "cod_opera", "1", "ga_enmora", "1,2,3"))))); var out = new ByteArrayOutputStream()) {
            var row = wb.getSheetAt(0).getRow(1);
            row.createCell(1).setCellValue(42);
            row.createCell(4).setCellFormula("1+1");
            wb.write(out);
            var invalid = reader.analyzeCartera(out.toByteArray());
            assertThat(invalid.report().invalid()).isOne();
            assertThat(invalid.report().issues()).filteredOn(issue -> issue.code().equals("CELL_TYPE_OR_FORMAT_INVALID"))
                    .extracting("column").containsExactlyInAnyOrder("des_client", "ga_vencido");
            assertThat(invalid.report().issues()).extracting("code").contains("AMOUNT_INVALID");
        }
    }
    @Test void marcadoresAusentesNoOcultanFechasInvalidasYDesconocidosRequierenRevision() throws Exception {
        for (String value : List.of("- -", "  -  -  ", " / / ", "00/00/0000", "")) {
            var row = row("001", "V"); row.put("fch_evento", value);
            var report = reader.read(excel(row));
            assertThat(report.invalid()).isZero();
            assertThat(report.issues()).extracting("code").contains("DATE_MISSING");
        }
        for (String value : List.of("2/29/2025", "13/1/2026", "--x", "1/1/0000")) {
            var row = row("001", "V"); row.put("fch_evento", value);
            assertThat(reader.read(excel(row)).issues()).extracting("code").contains("DATE_INVALID");
        }
        var row = row("001", "?"); var report = reader.read(excel(row));
        assertThat(report.invalid()).isEqualTo(1); assertThat(report.eligible()).isZero(); assertThat(report.excluded()).isZero();
        assertThat(report.issues()).extracting("code").contains("EXECUTION_FLAG_INVALID");
    }
}
