package com.ffdl.webjudicial.historico.service;

import static com.ffdl.webjudicial.historico.dto.HistoricalPlanningInputs.hash;

import com.ffdl.webjudicial.auth.security.AccesoExpedientes;
import com.ffdl.webjudicial.historico.dto.HistoricalPreview.Position;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import javax.sql.DataSource;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Profile;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.databind.json.JsonMapper;

@Service
@Profile("historical-decisions-lab")
@ConditionalOnProperty(name = {"historico.decisions.enabled", "historico.migration.lab-enabled"}, havingValue = "true")
public class HistoricalPendingActions {
    private static final int PAGE_SIZE = 20;
    private static final int MAX_PLAINTEXT = 1_048_560;
    private static final int MAX_BATCH_PLAINTEXT = 16 * 1024 * 1024;
    private static final JsonMapper JSON = JsonMapper.builder().build();
    private static final SecureRandom RANDOM = new SecureRandom();
    private static final String FROM = """
            from historico7b.actuacion_pendiente p
            left join historico7b.caso_importado i on i.origen=p.caso_origen
            left join public.casos c on c.id=i.caso_id and c.sucursal_id=p.sucursal_id
            left join public.sucursales s on s.id=c.sucursal_id and s.codigo=p.codigo_sucursal
            where (? or (p.sucursal_id=? and s.id is not null))
            """;
    private static final RowMapper<Summary> SUMMARY = (row, n) -> new Summary(row.getObject("referencia", UUID.class),
            row.getString("archivo"), row.getInt("hoja"), row.getInt("fila"), row.getString("motivo"),
            row.getObject("caso_id", Integer.class));
    private static final RowMapper<Encrypted> ENCRYPTED = (row, n) -> new Encrypted(SUMMARY.mapRow(row, n),
            row.getString("origen"), row.getString("caso_origen"), row.getObject("sucursal_id", Integer.class),
            row.getString("codigo_sucursal"), row.getString("clave"), row.getBytes("nonce"), row.getBytes("contenido"));
    private final JdbcTemplate sql;
    private final AccesoExpedientes access;
    private final String keyFile;

    public HistoricalPendingActions(DataSource source, AccesoExpedientes access,
            @Value("${historico.migration.pending-key-file:}") String keyFile) {
        this.sql = new JdbcTemplate(source);
        this.access = access;
        this.keyFile = keyFile;
    }

    public record Summary(UUID id, String sha256, Integer sheet, Integer row, String reason, Integer caseId) {
        @Override public String toString() { return "HistoricalPendingSummary[redacted]"; }
        Summary forBranch() { return new Summary(id, null, null, null, reason, caseId); }
    }
    public record Detail(Summary pending, HistoricalActionSource source) {
        @Override public String toString() { return "HistoricalPendingDetail[redacted]"; }
    }
    record Candidate(String origin, Position position, String reason, String caseOrigin, Integer branch,
                     String branchCode, HistoricalActionSource source) {}
    record Key(String id, SecretKeySpec secret) {
        @Override public String toString() { return "HistoricalPendingKey[redacted]"; }
    }
    private record Encrypted(Summary summary, String origin, String caseOrigin, Integer branch, String branchCode,
                             String keyId, byte[] nonce, byte[] content) {}
    record ReviewSource(String origin, String caseOrigin, Summary summary, HistoricalActionSource source) {}

    boolean installed() {
        return Boolean.TRUE.equals(sql.queryForObject(
                "select to_regclass('historico7b.actuacion_pendiente') is not null", Boolean.class));
    }

    Key key() {
        if (keyFile.isBlank()) return null;
        try {
            var file = Path.of(keyFile);
            if (!Files.isRegularFile(file, LinkOption.NOFOLLOW_LINKS)) return null;
            try (var stream = Files.newInputStream(file)) {
                String base64 = new String(stream.readNBytes(65), StandardCharsets.US_ASCII).strip();
                if (!base64.matches("[A-Za-z0-9+/]{43}=")) return null;
                byte[] raw = Base64.getDecoder().decode(base64);
                if (raw.length != 32 || !base64.equals(Base64.getEncoder().encodeToString(raw))) return null;
                return new Key(hash(base64), new SecretKeySpec(raw, "AES"));
            }
        } catch (IOException | IllegalArgumentException | SecurityException ex) { return null; }
    }

    Map<String, Boolean> existing(String file, Key key, Set<String> authorizedOrigins) {
        return sql.query("select p.*,null::int as caso_id from historico7b.actuacion_pendiente p where archivo=?",
                ENCRYPTED, file).stream().filter(row -> authorizedOrigins == null || authorizedOrigins.contains(row.origin()))
                .collect(Collectors.toMap(Encrypted::origin, row -> decrypt(row, key) != null));
    }

    static boolean recoverable(List<Candidate> candidates) {
        long total = 0;
        for (var candidate : candidates) {
            if (candidate.source() == null) return false;
            int bytes = JSON.writeValueAsBytes(candidate.source()).length;
            total += bytes;
            if (bytes > MAX_PLAINTEXT || total > MAX_BATCH_PLAINTEXT) return false;
        }
        return true;
    }

    void save(int execution, String file, Candidate candidate, Key key) {
        if (key == null || candidate.source() == null) throw unavailable();
        byte[] plaintext = JSON.writeValueAsBytes(candidate.source());
        if (plaintext.length > MAX_PLAINTEXT) throw unavailable();
        byte[] nonce = new byte[12];
        RANDOM.nextBytes(nonce);
        byte[] aad = aad(file, candidate.origin(), candidate.position().sheet(), candidate.position().row(),
                candidate.reason(), candidate.caseOrigin(), candidate.branch(), candidate.branchCode(), key.id());
        try {
            byte[] content = cipher(Cipher.ENCRYPT_MODE, key, nonce, aad).doFinal(plaintext);
            sql.update("""
                    insert into historico7b.actuacion_pendiente(origen,archivo,hoja,fila,ejecucion_id,
                         caso_origen,sucursal_id,codigo_sucursal,motivo,clave,nonce,contenido)
                    values (?,?,?,?,?,?,?,?,?,?,?,?)
                    """, candidate.origin(), file, candidate.position().sheet(), candidate.position().row(), execution,
                    candidate.caseOrigin(), candidate.branch(), candidate.branchCode(), candidate.reason(), key.id(), nonce, content);
        } catch (GeneralSecurityException ex) { throw unavailable(); }
    }

    int count(int execution) {
        return sql.queryForObject("select count(*) from historico7b.actuacion_pendiente where ejecucion_id=?", Integer.class, execution);
    }

    @Transactional(readOnly = true, timeout = 4)
    public List<Summary> list(HistoricalPreviewStore.Scope scope, int page) {
        var branch = validate(scope);
        if (page < 0 || page > 10_000) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "PAGE_INVALID");
        return sql.query("select p.referencia,p.archivo,p.hoja,p.fila,p.motivo,c.id as caso_id " + FROM +
                " order by p.fecha desc,p.referencia limit ? offset ?", SUMMARY, scope.global(), branch, PAGE_SIZE, page * PAGE_SIZE)
                .stream().map(result -> scope.global() ? result : result.forBranch()).toList();
    }

    @Transactional(readOnly = true, timeout = 4)
    public Detail detail(HistoricalPreviewStore.Scope scope, UUID id) {
        var review = reviewSource(scope, id);
        return scope.global() ? new Detail(review.summary(), review.source())
                : new Detail(review.summary().forBranch(), review.source().forBranch());
    }

    ReviewSource reviewSource(HistoricalPreviewStore.Scope scope, UUID id) {
        var branch = validate(scope);
        var selected = sql.query("select p.*,c.id as caso_id " + FROM + " and p.referencia=?",
                ENCRYPTED, scope.global(), branch, id).stream().findFirst()
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "PENDING_ACTION_NOT_AVAILABLE"));
        var source = decrypt(selected, key());
        if (source == null) throw unavailable();
        return new ReviewSource(selected.origin(), selected.caseOrigin(), selected.summary(), source);
    }

    private static HistoricalActionSource decrypt(Encrypted selected, Key key) {
        if (key == null || !key.id().equals(selected.keyId())) return null;
        var metadata = selected.summary();
        byte[] aad = aad(metadata.sha256(), selected.origin(), metadata.sheet(), metadata.row(), metadata.reason(),
                selected.caseOrigin(), selected.branch(), selected.branchCode(), key.id());
        try {
            var plaintext = cipher(Cipher.DECRYPT_MODE, key, selected.nonce(), aad).doFinal(selected.content());
            return JSON.readValue(plaintext, HistoricalActionSource.class);
        } catch (GeneralSecurityException | tools.jackson.core.JacksonException ex) { return null; }
    }

    private Integer validate(HistoricalPreviewStore.Scope scope) {
        var actual = access.lecturaConRol();
        var actor = actual.alcance();
        if (!actor.usuarioId().equals(scope.owner()) || !actual.rol().equals(scope.role()))
            throw AccesoExpedientes.denegado();
        if (scope.global()) {
            if (!actor.admin()) throw AccesoExpedientes.denegado();
            return null;
        }
        if (!List.of("Asistente", "Asesor legal").contains(actual.rol()) || actor.sucursalId() == null ||
                !scope.branches().equals(java.util.Set.of(actor.sucursalId()))) throw AccesoExpedientes.denegado();
        return actor.sucursalId();
    }

    private static Cipher cipher(int mode, Key key, byte[] nonce, byte[] aad) throws GeneralSecurityException {
        var cipher = Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(mode, key.secret(), new GCMParameterSpec(128, nonce));
        cipher.updateAAD(aad);
        return cipher;
    }

    private static byte[] aad(String file, String origin, int sheet, int row, String reason, String caseOrigin,
                              Integer branch, String branchCode, String keyId) {
        return JSON.writeValueAsBytes(java.util.Arrays.asList("H2B-PENDING-1", file, origin, sheet, row, reason,
                caseOrigin, branch, branchCode, keyId));
    }

    static ResponseStatusException unavailable() {
        return new ResponseStatusException(HttpStatus.CONFLICT, "MIGRATION_PENDING_EVIDENCE_UNAVAILABLE");
    }
}
