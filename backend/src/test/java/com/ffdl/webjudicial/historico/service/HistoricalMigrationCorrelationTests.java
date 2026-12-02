package com.ffdl.webjudicial.historico.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.ffdl.webjudicial.historico.dto.HistoricalPreview.Position;
import java.io.ByteArrayOutputStream;
import java.time.Clock;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class HistoricalMigrationCorrelationTests {
    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void conservaSerialYUbicacionPeroBloqueaFechasSinConfundirNumerosOrdinarios(boolean date1904) throws Exception {
        byte[] bytes;
        try (var book = new XSSFWorkbook(); var output = new ByteArrayOutputStream()) {
            book.getCTWorkbook().getWorkbookPr().setDate1904(date1904);
            var sheet = book.createSheet("Resumen");
            var header = sheet.createRow(0);
            var labels = List.of("Correlativo", "Sucursal", "No. de expediente", "Última gestión");
            for (int column = 0; column < labels.size(); column++) header.createCell(column).setCellValue(labels.get(column));
            for (int index = 1; index <= 5; index++) {
                var row = sheet.createRow(index);
                row.createCell(0);
                row.createCell(1).setCellValue("Sucursal sintética");
                row.createCell(2).setCellValue("SINT-" + index);
            }
            var dated = book.createCellStyle();
            dated.setDataFormat((short) 14);
            sheet.getRow(1).getCell(0).setCellValue(44_559);
            sheet.getRow(1).getCell(0).getCTCell().setV("44559");
            sheet.getRow(1).getCell(0).setCellStyle(dated);
            var custom = book.createCellStyle();
            custom.setDataFormat(book.createDataFormat().getFormat("yyyy-mm-dd hh:mm"));
            sheet.getRow(2).getCell(0).setCellValue(44_559.5);
            sheet.getRow(2).getCell(0).setCellStyle(custom);
            sheet.getRow(3).getCell(0).setCellValue(44_559);
            sheet.getRow(3).getCell(0).getCTCell().setV("44559");
            sheet.getRow(4).getCell(0).setCellValue("29/12/2021");
            sheet.getRow(5).getCell(0).setCellFormula("DATE(2021,12,29)");
            sheet.getRow(5).getCell(0).setCellStyle(dated);
            book.write(output);
            bytes = output.toByteArray();
        }
        var analyzer = new HistoricalPreviewAnalyzer(Clock.systemUTC());
        var capture = analyzer.analyze(bytes, "sintetico.xlsx", HistoricalPreviewCatalogs.Snapshot.unavailable(),
                HistoricalBranchScope.Resolution.unavailable(), null, true);
        assertThat(capture.cases()).hasSize(5);
        var first = capture.cases().getFirst().correlativo();
        assertThat(first.origin()).isEqualTo(new Position(1, 2, 1));
        assertThat(first.original()).isEqualTo("44559");
        assertThat(capture.cases().stream().map(item -> item.correlativo().type()))
                .containsExactly("DATE", "DATE", "NUMERIC", "STRING", "FORMULA");
        for (var item : capture.cases()) {
            var issues = new ArrayList<String>();
            HistoricalMigrationEngine.checkSource(item, capture.migration().get(item.number()), Set.of(), issues);
            if (item.number() <= 2) assertThat(issues).contains("CORRELATIVE_DATE_FORMAT", "CORRELATIVE_UNVERIFIED");
            else if (item.number() == 3) assertThat(issues).doesNotContain("CORRELATIVE_DATE_FORMAT", "CORRELATIVE_UNVERIFIED");
            else assertThat(issues).contains("CORRELATIVE_UNVERIFIED").doesNotContain("CORRELATIVE_DATE_FORMAT");
        }
    }
}
