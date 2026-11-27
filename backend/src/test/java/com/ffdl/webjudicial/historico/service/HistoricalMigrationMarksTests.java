package com.ffdl.webjudicial.historico.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.ffdl.webjudicial.historico.dto.HistoricalActionReport;
import com.ffdl.webjudicial.historico.dto.HistoricalReport.Location;
import java.util.HashMap;
import java.util.List;
import java.util.Set;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;

class HistoricalMigrationMarksTests {
    @Test
    void distingueMarcaAprobadaVacioExcepcionYColumnaAusenteSinEjecutarImportacion() throws Exception {
        try (var workbook = new XSSFWorkbook()) {
            var row = workbook.createSheet().createRow(1);
            var keys = List.of("demandapresentada", "conlugar", "desistido", "oficiosentregadosporjuzgado",
                    "oficiosdebancospresentado", "oficiodesalariopresentado");
            var columns = new HashMap<String, Integer>();
            for (int i = 0; i < keys.size(); i++) columns.put(keys.get(i), i);
            row.createCell(0).setCellValue("X");
            row.createCell(1).setCellValue(" X ");
            row.createCell(2).setBlank();
            row.createCell(4).setCellValue("N/A");
            row.createCell(5).setCellFormula("1=1");

            var reader = new HistoricalWorkbookReader();
            var capture = HistoricalMigrationSource.read(workbook, reader, "synthetic-case", new Location(1, 2),
                    row, columns, Set.of(), HistoricalActionReport.empty());
            assertThat(capture.flags()).containsEntry("con_lugar", true).containsEntry("desistido", false)
                    .containsEntry("oficios_entregados_juzgado", false)
                    .containsEntry("archivado", false).containsEntry("transaccion", false)
                    .containsEntry("oficios_bancos_presentados", false).doesNotContainKey("oficio_salario_presentado");
            assertThat(capture.marks().get("con_lugar").original()).isEqualTo(" X ");
            assertThat(capture.marks().get("oficios_bancos_presentados").original()).isEqualTo("N/A");
            assertThat(capture.marks().get("oficios_bancos_presentados").cause()).isEqualTo("NO_APLICA");
            assertThat(capture.marks().get("archivado").cause()).isEqualTo("COLUMN_ABSENT");
            assertThat(HistoricalMigrationEngine.unverifiedFlags(capture))
                    .containsExactly("oficio_salario_presentado");

            columns.put("archivado", 6);
            columns.put("transaccion", 7);
            row.createCell(6).setCellValue("X");
            row.createCell(7).setCellValue("X");
            row.getCell(4).setCellValue("X");
            row.getCell(5).removeFormula();
            row.getCell(5).setBlank();
            var complete = HistoricalMigrationSource.read(workbook, reader, "synthetic-case", new Location(1, 2),
                    row, columns, Set.of(), HistoricalActionReport.empty());
            assertThat(complete.flags()).containsEntry("archivado", false).containsEntry("transaccion", false);
            assertThat(complete.marks().get("archivado").value()).isTrue();
            assertThat(complete.marks().get("transaccion").value()).isTrue();
            assertThat(HistoricalMigrationEngine.unverifiedFlags(complete)).isEmpty();

            row.getCell(7).setCellValue("N/A");
            var noAplica = HistoricalMigrationSource.read(workbook, reader, "synthetic-case", new Location(1, 2),
                    row, columns, Set.of(), HistoricalActionReport.empty());
            assertThat(noAplica.flags()).containsEntry("transaccion", false);
            assertThat(noAplica.marks().get("transaccion").cause()).isEqualTo("NO_APLICA");
            assertThat(HistoricalMigrationEngine.unverifiedFlags(noAplica)).isEmpty();

            row.getCell(7).setCellValue("PENDIENTE");
            var exception = HistoricalMigrationSource.read(workbook, reader, "synthetic-case", new Location(1, 2),
                    row, columns, Set.of(), HistoricalActionReport.empty());
            assertThat(HistoricalMigrationEngine.unverifiedFlags(exception)).containsExactly("transaccion");
        }
    }
}
