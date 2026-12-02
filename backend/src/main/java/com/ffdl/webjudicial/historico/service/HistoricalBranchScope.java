package com.ffdl.webjudicial.historico.service;

import com.ffdl.webjudicial.auth.dto.UsuarioAutenticadoDto;
import com.ffdl.webjudicial.auth.dto.VistaPreviaDto;
import java.util.*;
import javax.sql.DataSource;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.dao.DataAccessException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.TransactionException;
import tools.jackson.databind.json.JsonMapper;

@Service
@ConditionalOnProperty(name = HistoricalBranchScope.ENABLED, havingValue = "true")
public class HistoricalBranchScope {
    public static final String ENABLED = "historico.preview.branch-scope.enabled";
    private final JdbcTemplate jdbc;
    private final Manifest manifest;

    public HistoricalBranchScope(DataSource source,
            @Value("${historico.preview.branch-scope.manifest:{}}") String manifest) {
        this.jdbc = new JdbcTemplate(source);
        this.manifest = JsonMapper.builder().build().readValue(manifest, Manifest.class);
    }

    public record Mapping(String literal, int id, String code) {}
    public record AuthorizedFile(String sha256, String summary, List<Mapping> branches, MigrationScope migration) {
        public AuthorizedFile(String sha256, String summary, List<Mapping> branches) {
            this(sha256, summary, branches, null);
        }
    }

    public record MigrationScope(List<String> cases, List<String> queuedActions, List<String> importedActions,
                                 Integer parties, Integer groups, boolean partyProofRequired) {
        public MigrationScope {
            cases = origins(cases);
            queuedActions = origins(queuedActions);
            importedActions = origins(importedActions);
            if (cases.isEmpty() || parties == null || parties < cases.size() || groups == null || groups < 0 ||
                    groups > cases.size() || !Collections.disjoint(queuedActions, importedActions))
                throw new IllegalArgumentException("Invalid authorized H2B totals");
        }

        private static List<String> origins(List<String> values) {
            if (values == null || values.stream().anyMatch(value -> value == null || !value.matches("[a-f0-9]{64}")) ||
                    new HashSet<>(values).size() != values.size())
                throw new IllegalArgumentException("Invalid authorized H2B origins");
            return values.stream().sorted().toList();
        }
    }
    public record Manifest(List<AuthorizedFile> files) {
        public Manifest {
            files = files == null ? List.of() : List.copyOf(files);
        }
    }
    public record Resolution(String summary, Map<String, Integer> branches, Map<Integer, String> codes) {
        public static Resolution unavailable() { return new Resolution(null, Map.of(), Map.of()); }
        public Integer resolve(String literal) { return branches.get(literal.strip()); }
        public Map<Integer, String> codesFor(Set<Integer> allowed) {
            var selected = new HashMap<>(codes);
            selected.keySet().retainAll(allowed);
            return Map.copyOf(selected);
        }
    }

    public static Optional<HistoricalPreviewStore.Scope> access(UsuarioAutenticadoDto user, VistaPreviaDto context,
                                                                 HistoricalBranchScope resolver) {
        if (context.activa()) return Optional.empty();
        if ("Admin".equals(user.rol()))
            return Optional.of(new HistoricalPreviewStore.Scope(user.id(), user.rol(), Set.of(), context.revision()));
        if (resolver == null || !Set.of("Asistente", "Asesor legal").contains(user.rol())) return Optional.empty();
        try {
            Set<Integer> branches = resolver.branches(user.sucursalId());
            if (!branches.isEmpty()) return Optional.of(new HistoricalPreviewStore.Scope(
                    user.id(), user.rol(), branches, context.revision()));
        } catch (DataAccessException | TransactionException ex) {
            // La falta de un catálogo vigente impide acreditar el alcance.
        }
        return Optional.empty();
    }

    @Transactional(readOnly = true, timeout = 5)
    public Set<Integer> branches(Integer branchId) {
        if (branchId == null || branchId <= 0) return Set.of();
        boolean exists = Boolean.TRUE.equals(jdbc.queryForObject(
                "select exists(select 1 from public.sucursales where id = ?)", Boolean.class, branchId));
        return exists ? Set.of(branchId) : Set.of();
    }

    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ, timeout = 5)
    public Resolution resolve(byte[] bytes) {
        String sha256 = new HistoricalWorkbookReader().hash(bytes);
        var file = authorizedFile(sha256);
        if (file == null) return Resolution.unavailable();
        var resolved = new HashMap<String, Integer>();
        var options = new HashMap<String, List<Mapping>>();
        for (var branch : file.branches())
            options.computeIfAbsent(branch.literal().strip(), key -> new ArrayList<>()).add(branch);
        var codes = currentCodes();
        options.forEach((literal, candidates) -> {
            if (!literal.isBlank() && candidates.size() == 1) {
                var candidate = candidates.getFirst();
                if (candidate.id() > 0 && candidate.code().equals(codes.get(candidate.id())))
                    resolved.put(literal, candidate.id());
            }
        });
        codes.keySet().retainAll(resolved.values());
        return new Resolution(file.summary(), Map.copyOf(resolved), Map.copyOf(codes));
    }

    MigrationScope migration(String sha256) {
        var file = authorizedFile(sha256);
        return file == null ? null : file.migration();
    }

    private AuthorizedFile authorizedFile(String sha256) {
        var matches = manifest.files().stream().filter(file -> sha256.equals(file.sha256())).toList();
        return matches.size() == 1 ? matches.getFirst() : null;
    }

    @Transactional(readOnly = true, timeout = 5)
    public boolean stillCurrent(Map<Integer, String> expected) {
        return expected.isEmpty() || currentCodes().entrySet().containsAll(expected.entrySet());
    }

    private Map<Integer, String> currentCodes() {
        var codes = new HashMap<Integer, String>();
        jdbc.query("select id, codigo from public.sucursales", row -> {
            codes.put(row.getInt("id"), row.getString("codigo"));
        });
        return codes;
    }
}
