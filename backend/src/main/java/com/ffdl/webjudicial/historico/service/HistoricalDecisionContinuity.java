package com.ffdl.webjudicial.historico.service;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;
import javax.sql.DataSource;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Profile;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

@Service
@Profile("historical-decisions-lab")
@ConditionalOnProperty(name = "historico.decisions.enabled", havingValue = "true")
public class HistoricalDecisionContinuity {
    private final JdbcTemplate sql;
    private final String generationFile;

    public HistoricalDecisionContinuity(DataSource dataSource, @Value("${historico.decisions.generation-file:}") String generationFile) {
        this.sql = new JdbcTemplate(dataSource);
        this.generationFile = generationFile;
    }

    public record Stamp(UUID generation, Map<String, Long> revisions) {}

    public boolean laboratory() {
        var identity = identity();
        return identity != null;
    }

    public Stamp stamp() {
        var identity = identity();
        if (identity == null || generationFile.isBlank()) return null;
        try (var input = Files.newInputStream(Path.of(generationFile))) {
            String value = new String(input.readNBytes(129), StandardCharsets.US_ASCII).strip();
            if (!value.startsWith(identity)) return null;
            String suffix = value.substring(identity.length());
            if (!suffix.matches("[a-f0-9]{8}(-[a-f0-9]{4}){3}-[a-f0-9]{12}")) return null;
            var revisions = sql.query("select catalogo, valor from historico7a.revision",
                    (row, n) -> Map.entry(row.getString(1), row.getLong(2))).stream()
                    .collect(Collectors.toUnmodifiableMap(Map.Entry::getKey, Map.Entry::getValue));
            return new Stamp(UUID.fromString(suffix), revisions);
        } catch (IOException | IllegalArgumentException | DataAccessException ex) {
            return null;
        }
    }

    private String identity() {
        try {
            return sql.queryForObject("""
                    select case when datname ~ '^importaciones7a_[a-f0-9]{12}$'
                         and current_setting('server_version_num')::integer / 10000 = 17
                         and to_regclass('historico7a.propuesta') is not null
                         then datname || '|' || oid || '|' end
                    from pg_database where datname = current_database()
                    """, String.class);
        } catch (DataAccessException ex) { return null; }
    }

    void lock(String catalog) {
        sql.query("select historico7a.bloquear(?)", row -> { }, catalog);
    }
}
