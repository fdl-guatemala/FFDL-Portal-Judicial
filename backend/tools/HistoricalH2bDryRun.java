package com.ffdl.webjudicial.historico.service;

import com.ffdl.webjudicial.historico.dto.HistoricalActionReport;
import com.ffdl.webjudicial.historico.dto.HistoricalPreview.Notice;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.time.Clock;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;
import org.springframework.web.server.ResponseStatusException;

/** Offline inspection of the migration capture. No connection or approval is simulated. */
public class HistoricalH2bDryRun {
    public static void main(String[] args) throws Exception {
        if (args.length != 2) throw new IllegalArgumentException("Uso: HistoricalH2bDryRun.java <libro> <directorio-nuevo>");
        Path book = Path.of(args[0]);
        var analyzer = new HistoricalPreviewAnalyzer(Clock.systemUTC());
        HistoricalPreviewStore.Capture capture;
        try {
            capture = analyzer.analyze(Files.readAllBytes(book), book.getFileName().toString(),
                    HistoricalPreviewCatalogs.Snapshot.unavailable(), HistoricalBranchScope.Resolution.unavailable(), null, true);
        } catch (ResponseStatusException ex) {
            System.err.println(ex.getReason());
            System.exit(1);
            return;
        }
        Path out = Files.createDirectory(Path.of(args[1]));
        var cases = new StringBuilder("hoja,fila,origen,integrantes_reconocidos,bloqueos_fuente,aprobaciones_catalogo,verificaciones_destino\n");
        var marks = new StringBuilder("archivo,hoja,fila,columna,origen,campo,tipo_original,sha256_original,original_utf8_base64,valor,motivo,valor_importacion,motivo_importacion\n");
        var conflicts = HistoricalMigrationEngine.conflictingCases(capture);
        int withoutMarkBlockers = 0;
        for (var item : capture.cases()) {
            var source = capture.migration().get(item.number());
            String caseOrigin = HistoricalMigrationEngine.origin(capture.sourceDigest(), "case", item.origin());
            var unresolved = HistoricalMigrationEngine.unverifiedFlags(source);
            if (unresolved.isEmpty()) withoutMarkBlockers++;
            if (source != null) source.marks().forEach((field, mark) -> {
                boolean exportOriginal = Set.of("APPROVED_X_TRUE","APPROVED_EMPTY_FALSE","EXPLICIT_BOOLEAN",
                        HistoricalApprovedRules.NO_APLICA).contains(mark.cause()) && mark.original() != null;
                marks.append(capture.sourceDigest()).append(',').append(item.origin().sheet()).append(',')
                        .append(item.origin().row()).append(',').append(mark.column()).append(',').append(caseOrigin)
                        .append(',').append(field).append(',').append(mark.originalType()).append(',').append(mark.originalDigest())
                        .append(',').append(exportOriginal ? Base64.getEncoder().encodeToString(mark.original().getBytes(StandardCharsets.UTF_8)) : "")
                        .append(',').append(Objects.toString(mark.value(), "")).append(',').append(mark.cause())
                        .append(',').append(Objects.toString(source.flags().get(field), "")).append(',')
                        .append(HistoricalApprovedRules.importCause(field, mark)).append('\n');
            });
            var distribution = source == null ? null : source.distribution();
            var blockers = new ArrayList<String>();
            HistoricalMigrationEngine.checkSource(item, source, conflicts, blockers);
            if (item.possibleDuplicate()) blockers.add("SOURCE_DUPLICATE");
            boolean hasDistribution = HistoricalMigrationParties.checkDistribution(distribution, blockers);
            if (hasDistribution && item.parties().size() > 1) blockers.add("INDIVIDUAL_PARTY_EVIDENCE_REQUIRED");
            String count = "CONFIRMED".equals(item.partyStatus()) ? Integer.toString(item.parties().size()) : "INDETERMINADO";
            String catalogs = item.catalogs().stream().filter(HistoricalMigrationEngine::catalogRequiresApproval)
                    .map(ref -> ref.catalog() + ":" + ref.status() + ":" + (ref.source() == null ? "SIN_CELDA" : ref.source().type()))
                    .collect(Collectors.joining("|"));
            cases.append(item.origin().sheet()).append(',').append(item.origin().row()).append(',')
                    .append(caseOrigin).append(',')
                    .append(count).append(',').append(String.join("|", blockers)).append(',').append(catalogs)
                    .append(",SUCURSAL|CONTINUIDAD|INVENTARIO_Y_RESERVA|DECISION_GRUPO\n");
        }
        var actions = new StringBuilder("hoja,fila,origen,fila_expediente_asociado,estado_lectura,motivo_h2b,sustento_lectura,fuente_conservable\n");
        var duplicate = capture.issues().stream()
                .filter(issue -> "POSSIBLE_DUPLICATE_CONTENT_REQUIRES_REVIEW".equals(issue.code()))
                .map(Notice::actionNumber).filter(Objects::nonNull).collect(Collectors.toSet());
        var issuesByAction = capture.issues().stream().filter(issue -> issue.actionNumber() != null)
                .collect(Collectors.groupingBy(Notice::actionNumber, Collectors.mapping(Notice::code, Collectors.toList())));
        var pending = new ArrayList<HistoricalPendingActions.Candidate>();
        for (var item : capture.actions()) {
            String parent = item.caseNumber() == null ? "" : String.valueOf(capture.cases().get(item.caseNumber() - 1).origin().row());
            String reason = item.caseNumber() == null ? "ASSOCIATION_UNVERIFIED" :
                    duplicate.contains(item.number()) ? "POSSIBLE_DUPLICATE" :
                    item.status() != HistoricalActionReport.State.ASSOCIATED || item.date() == null ||
                    item.description() == null || item.description().isBlank() ? "SOURCE_CONTENT_UNVERIFIED" : "AUTHOR_UNKNOWN";
            var codes = new ArrayList<String>();
            if (item.reason() != null) codes.add(item.reason());
            codes.addAll(issuesByAction.getOrDefault(item.number(), List.of()));
            String origin = HistoricalMigrationEngine.origin(capture.sourceDigest(), "action", item.origin());
            var source = capture.actionSources().get(item.number());
            var candidate = new HistoricalPendingActions.Candidate(origin, item.origin(), reason, null, null, null, source);
            pending.add(candidate);
            actions.append(item.origin().sheet()).append(',').append(item.origin().row()).append(',')
                    .append(origin).append(',')
                    .append(parent).append(',').append(item.status()).append(',').append(reason).append(',')
                    .append(String.join("|", codes.stream().distinct().sorted().toList())).append(',')
                    .append(HistoricalPendingActions.recoverable(List.of(candidate)) ? "SI" : "NO").append('\n');
        }
        List<String> sheetProblems = capture.issues().stream()
                .filter(i -> "UNRECOGNIZED_SHEET".equals(i.code()) || "ORPHAN_OR_UNRESOLVED_SHEET".equals(i.code()))
                .map(i -> i.origin().sheet() + "," + i.origin().row() + "," + i.code()).distinct().toList();
        Files.writeString(out.resolve("expedientes.csv"), cases, StandardOpenOption.CREATE_NEW);
        Files.writeString(out.resolve("marcas.csv"), marks, StandardOpenOption.CREATE_NEW);
        Files.writeString(out.resolve("resumen-marcas.txt"), "Regla " + HistoricalApprovedRules.VERSION +
                "\nExpedientes analizados: " + capture.cases().size() +
                "\nExpedientes sin bloqueos de marcas: " + withoutMarkBlockers +
                "\nExpedientes con marcas pendientes: " + (capture.cases().size() - withoutMarkBlockers) + "\n", StandardOpenOption.CREATE_NEW);
        Files.writeString(out.resolve("actuaciones.csv"), actions, StandardOpenOption.CREATE_NEW);
        Files.writeString(out.resolve("hojas.csv"), "hoja,fila,motivo\n" + String.join("\n", sheetProblems) + "\n",
                StandardOpenOption.CREATE_NEW);
        System.out.println("SHA-256 " + capture.sourceDigest());
        System.out.println("Expedientes " + capture.cases().size() + " | Actuaciones " + capture.actions().size() +
                " | Asociadas " + capture.summary().linkedActions() + " | Pendientes " + capture.summary().pendingActions() +
                " | Omitidas " + capture.summary().omittedActions());
        System.out.println("Contenido conservable dentro de los límites de 7D: " + HistoricalPendingActions.recoverable(pending));
    }
}
