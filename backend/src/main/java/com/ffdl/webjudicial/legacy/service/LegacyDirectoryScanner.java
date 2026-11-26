package com.ffdl.webjudicial.legacy.service;

import com.ffdl.webjudicial.legacy.config.LegacyImportProperties;
import com.ffdl.webjudicial.legacy.dto.LegacyReport;
import java.io.IOException;
import java.nio.file.*;
import java.nio.file.attribute.BasicFileAttributes;
import java.nio.file.attribute.FileTime;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Clock;
import java.time.Instant;
import java.util.*;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;

/** Sondeo local, sin repositorios ni transacciones. Todo el estado se conserva solo en memoria. */
public final class LegacyDirectoryScanner {
    private static final Logger log = LoggerFactory.getLogger(LegacyDirectoryScanner.class);
    private static final int MAX_FILES = 1000;
    private final LegacyImportProperties properties;
    private final LegacyExcelReader reader;
    private final Clock clock;
    private final Map<Path, Observation> observed = new HashMap<>();
    private final Map<Path, String> completed = new HashMap<>();
    private volatile List<LegacyReport> lastReports = List.of();
    private record Stamp(long size, FileTime modified, Object key) {}
    private record Observation(Stamp stamp, Instant since) {}

    public LegacyDirectoryScanner(LegacyImportProperties properties, LegacyExcelReader reader) {
        this(properties, reader, Clock.systemUTC());
    }
    public LegacyDirectoryScanner(LegacyImportProperties properties, LegacyExcelReader reader, Clock clock) {
        this.properties = properties;
        this.reader = reader;
        this.clock = clock;
    }
    public List<LegacyReport> lastReports() { return lastReports; }

    @Scheduled(fixedDelayString = "${legacy.import.poll-interval:60s}")
    public synchronized void scan() {
        if (!properties.enabled()) return;
        if (!properties.dryRun()) throw new IllegalStateException("Solo DRY-RUN está implementado");
        var reports = new ArrayList<LegacyReport>();
        var present = new HashSet<Path>();
        try (var files = Files.newDirectoryStream(properties.directoryPath(), path ->
                path.getFileName().toString().toLowerCase(Locale.ROOT).endsWith(".xlsx")
                        && !path.getFileName().toString().startsWith("~$"))) {
            int count = 0;
            for (Path path : files) {
                if (++count > MAX_FILES) { reports.add(LegacyReport.fileError("TOO_MANY_FILES")); break; }
                if (!Files.isRegularFile(path, LinkOption.NOFOLLOW_LINKS)) continue;
                present.add(path);
                try { inspect(path, reports); }
                catch (IOException | SecurityException e) { reports.add(LegacyReport.fileError("FILE_UNAVAILABLE")); }
            }
            observed.keySet().retainAll(present);
            completed.keySet().retainAll(present);
        } catch (IOException | SecurityException e) {
            reports.add(LegacyReport.fileError("DIRECTORY_UNAVAILABLE"));
        }
        lastReports = List.copyOf(reports);
        // Solo contadores y códigos propios; nunca nombres de archivo, rutas, valores ni stack traces.
        for (var report : reports) log.info("Legacy DRY-RUN: filas={}, elegibles={}, excluidos={}, invalidos={}, advertencias={}, erroresArchivo={}",
                report.totalRows(), report.eligible(), report.excluded(), report.invalid(), report.warnings(), !report.fileValid());
    }
    private Stamp stamp(Path path) throws IOException {
        var attr = Files.readAttributes(path, BasicFileAttributes.class, LinkOption.NOFOLLOW_LINKS);
        if (!attr.isRegularFile()) throw new IOException();
        return new Stamp(attr.size(), attr.lastModifiedTime(), attr.fileKey());
    }
    private void inspect(Path path, List<LegacyReport> reports) throws IOException {
        var now = clock.instant();
        var before = stamp(path);
        var previous = observed.get(path);
        if (previous == null || !previous.stamp().equals(before)) {
            observed.put(path, new Observation(before, now));
            return;
        }
        if (now.isBefore(previous.since().plus(properties.stabilityWindow()))
                || now.isBefore(before.modified().toInstant().plus(properties.stabilityWindow()))) return;
        if (before.size() > LegacyExcelReader.MAX_BYTES) {
            reports.add(LegacyReport.fileError("FILE_TOO_LARGE"));
            return;
        }
        byte[] bytes;
        try (var input = Files.newInputStream(path, LinkOption.NOFOLLOW_LINKS)) {
            bytes = input.readNBytes(LegacyExcelReader.MAX_BYTES + 1);
        }
        if (bytes.length > LegacyExcelReader.MAX_BYTES) {
            reports.add(LegacyReport.fileError("FILE_TOO_LARGE")); return;
        }
        var after = stamp(path);
        if (!before.equals(after)) { observed.put(path, new Observation(after, now)); return; }
        String digest = digest(bytes);
        var cached = completed.get(path);
        if (digest.equals(cached)) return;
        var report = reader.read(bytes);
        // Un archivo que cambió durante el análisis debe observarse de nuevo.
        var finalStamp = stamp(path);
        if (!after.equals(finalStamp)) { observed.put(path, new Observation(finalStamp, now)); return; }
        completed.put(path, digest);
        reports.add(report);
    }
    private String digest(byte[] bytes) {
        try { return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes)); }
        catch (NoSuchAlgorithmException e) { throw new IllegalStateException("SHA-256 no disponible"); }
    }
}
