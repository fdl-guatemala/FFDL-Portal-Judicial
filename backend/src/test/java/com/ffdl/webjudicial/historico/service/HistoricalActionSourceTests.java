package com.ffdl.webjudicial.historico.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.ffdl.webjudicial.historico.dto.HistoricalActionReport.State;
import com.ffdl.webjudicial.historico.dto.HistoricalPreview.Action;
import com.ffdl.webjudicial.historico.dto.HistoricalPreview.Position;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

class HistoricalActionSourceTests {
    @Test
    void recuperaCeldasEIdentificadoresOriginalesYCubreSuProyeccionRestringida() throws Exception {
        try (var book = new XSSFWorkbook()) {
            var sheet = book.createSheet("Ficha sintética");
            var labels = sheet.createRow(0);
            labels.createCell(0).setCellValue("No. de expediente");
            labels.createCell(1).setCellValue("Sucursal");
            var values = sheet.createRow(1);
            values.createCell(0).setCellValue("  SIN-COTEJO-01 ");
            values.createCell(1).setCellValue("Por acreditar");
            var headers = sheet.createRow(2);
            headers.createCell(0).setCellValue("Fecha");
            headers.createCell(1).setCellValue("Gestiones");
            var row = sheet.createRow(3);
            row.createCell(0).setCellFormula("DATE(2020,11,21)");
            row.createCell(1).setCellValue("  Actuación sintética  ");
            var action = new Action(new Position(1, 4, null), null, null, null, null, null,
                    State.PENDING, "FORMULA_REQUIRES_REVIEW", 1);

            var identity = HistoricalActionSource.identityEvidence(sheet, new HistoricalWorkbookReader());
            assertThat(identity).extracting(HistoricalActionSource.IdentityCell::field).containsExactly("EXPEDIENTE", "BRANCH");
            assertThat(identity.getFirst().row()).isEqualTo(2);
            assertThat(identity.getFirst().original().text()).isEqualTo("  SIN-COTEJO-01 ");
            var source = HistoricalActionSource.from(book, row, 0, 1, action, null, identity);
            var json = JsonMapper.builder().build();
            assertThat(json.readValue(json.writeValueAsBytes(source), HistoricalActionSource.class)).isEqualTo(source);
            assertThat(source.date().text()).isEqualTo("DATE(2020,11,21)");
            assertThat(source.description().text()).isEqualTo("  Actuación sintética  ");
            assertThat(source.forBranch().identityEvidence()).isEmpty();
            assertThat(source.forBranch().date().text()).isNull();
            assertThat(source.forBranch().description().text()).isEqualTo(source.description().text());
        }
    }
}
