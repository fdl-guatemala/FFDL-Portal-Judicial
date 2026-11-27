package com.ffdl.webjudicial.historico.service;

import static com.ffdl.webjudicial.historico.dto.HistoricalPlanningInputs.hash;

import com.ffdl.webjudicial.auditoria.dto.AuditoriaDto;
import com.ffdl.webjudicial.auditoria.service.AuditoriaService;
import com.ffdl.webjudicial.auth.security.AccesoExpedientes;
import com.ffdl.webjudicial.historico.service.HistoricalPendingActions.ReviewSource;
import com.ffdl.webjudicial.historico.service.HistoricalPreviewStore.Scope;
import java.sql.SQLException;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import javax.sql.DataSource;
import org.apache.poi.ss.usermodel.DateUtil;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Profile;
import org.springframework.dao.DataAccessException;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
@Profile("historical-decisions-lab")
@ConditionalOnProperty(name = {"historico.decisions.enabled", "historico.migration.lab-enabled",
        "historico.migration.pending-resolution-lab-enabled"}, havingValue = "true")
public class HistoricalPendingResolution {
    private static final Set<String> REASONS = Set.of("AUTORIA_INSUFICIENTE", "VINCULO_INSUFICIENTE", "EVIDENCIA_CONTRADICTORIA");
    private static final String EVENTS = """
            select origen,id,accion,actor_id,fecha,motivo,caso_id,autor_id,actuacion_id,acreditacion,generacion,evidencia
            from historico7b.actuacion_pendiente_evento
            """;
    private static final RowMapper<Recorded> EVENT = (row, index) -> new Recorded(row.getString("origen"),
            row.getObject("acreditacion", UUID.class), row.getObject("generacion", UUID.class), row.getString("evidencia"),
            new Event(row.getLong("id"), row.getString("accion"), row.getInt("actor_id"),
                    row.getObject("fecha", OffsetDateTime.class), row.getString("motivo"),
                    row.getObject("caso_id", Integer.class), row.getObject("autor_id", Integer.class),
                    row.getObject("actuacion_id", Integer.class)));
    private final JdbcTemplate sql;
    private final HistoricalPendingActions pending;
    private final HistoricalDecisionContinuity continuity;
    private final AccesoExpedientes access;
    private final AuditoriaService audit;

    public HistoricalPendingResolution(DataSource dataSource, HistoricalPendingActions pending,
            HistoricalDecisionContinuity continuity, AccesoExpedientes access, AuditoriaService audit) {
        this.sql = new JdbcTemplate(dataSource);
        this.pending = pending;
        this.continuity = continuity;
        this.access = access;
        this.audit = audit;
    }

    public record Proof(UUID id, int caseId, int correlativo, String branch, int authorId, String author,
                        String associationDigest, String authorDigest, String fingerprint) {
        @Override public String toString() { return "HistoricalResolutionProof[redacted]"; }
    }
    public record Event(long id, String decision, int reviewerId, OffsetDateTime at, String reason,
                        Integer caseId, Integer authorId, Integer actionId) {}
    public record Review(Proof proof, String blocker, boolean resolved, boolean writeAllowed, List<Event> events) {
        @Override public String toString() { return "HistoricalResolutionReview[redacted]"; }
    }
    public record Command(UUID requestId, String decision, UUID proofId, String fingerprint, String reason, boolean confirmed) {}
    private record Recorded(String origin, UUID proofId, UUID generation, String evidence, Event event) {}
    private record ActionData(LocalDate date, String description) {}

    public boolean available() {
        return continuity.laboratory() && Boolean.TRUE.equals(sql.queryForObject(
                "select to_regprocedure('historico7b.cercar_actuacion(integer)') is not null", Boolean.class));
    }

    @Transactional(readOnly = true, timeout = 4)
    public Review review(Scope scope, UUID reference, int page) {
        if (page < 0 || page > 10_000) throw error(HttpStatus.BAD_REQUEST, "PAGE_INVALID");
        var source = pending.reviewSource(scope, reference);
        var stamp = continuity.stamp();
        var proof = stamp == null ? null : proof(source, stamp.generation());
        boolean closed = resolved(source.origin());
        boolean canWrite = stamp != null && Boolean.TRUE.equals(sql.queryForObject("""
                select exists(select 1 from historico7b.permiso p join historico7b.generacion g on p.generacion=g.valor
                where p.actor_id=? and p.vigente and g.abierta and g.valor=?)
                """, Boolean.class, scope.owner(), stamp.generation()));
        var events = sql.query(EVENTS + " where origen=? order by id desc limit 20 offset ?", EVENT,
                source.origin(), page * 20).stream().map(Recorded::event).toList();
        return new Review(proof, blocker(source, proof), closed, canWrite && !closed, events);
    }

    @Transactional(timeout = 6)
    public Event decide(Scope scope, UUID reference, Command command, Runnable revalidate) {
        if (!available()) throw error(HttpStatus.NOT_FOUND, "PENDING_RESOLUTION_DISABLED");
        if (!valid(command))
            throw error(HttpStatus.BAD_REQUEST, "PENDING_CONFIRMATION_REQUIRED");
        var reviewer = access.escritura();
        if (!reviewer.usuarioId().equals(scope.owner()) || reviewer.admin() != scope.global())
            throw AccesoExpedientes.denegado();
        try {
            sql.execute("set local transaction_timeout='5s'");
            sql.execute("set local lock_timeout='250ms'");
            continuity.lock("estados"); // Locks roles, users and branches before taking H2B locks.
            var generation = sql.queryForObject("select historico7b.cercar_actuacion(?)", UUID.class, scope.owner());
            revalidate.run();
            var stamp = continuity.stamp();
            if (generation == null || stamp == null || !generation.equals(stamp.generation()))
                throw error(HttpStatus.FORBIDDEN, "MIGRATION_PERMIT_REQUIRED");
            var source = pending.reviewSource(scope, reference);
            var previous = sql.query(EVENTS + " where actor_id=? and solicitud=?", EVENT, scope.owner(), command.requestId())
                    .stream().findFirst().orElse(null);
            if (previous != null) {
                if (!previous.origin().equals(source.origin()) || !previous.generation().equals(generation) ||
                        !previous.event().decision().equals(command.decision()) ||
                        !Objects.equals(previous.proofId(), command.proofId()) ||
                        (command.fingerprint() != null && !command.fingerprint().equals(previous.evidence())) ||
                        !Objects.equals(previous.event().reason(), command.reason())) throw conflict("REQUEST_ALREADY_USED");
                revalidate.run();
                if (!stamp.equals(continuity.stamp())) throw conflict("MIGRATION_CONTINUITY_CHANGED");
                return previous.event();
            }
            if (resolved(source.origin())) throw conflict("PENDING_ALREADY_RESOLVED");
            var proof = proof(source, generation);
            boolean migrate = "MIGRAR".equals(command.decision());
            Integer actionId = null;
            if (migrate) {
                var blocker = blocker(source, proof);
                if (blocker != null) throw conflict(blocker);
            }
            if (!Objects.equals(proof == null ? null : proof.id(), command.proofId()) ||
                    !Objects.equals(proof == null ? null : proof.fingerprint(), command.fingerprint()))
                throw conflict("PENDING_PROOF_CHANGED");
            if (migrate) {
                var data = literal(source.source());
                if (Boolean.TRUE.equals(sql.queryForObject("""
                        select exists(select 1 from public.actuaciones
                        where caso_id=? and fecha=? and btrim(descripcion)=?)
                        """, Boolean.class, proof.caseId(), data.date(), data.description())))
                    throw conflict("PENDING_POSSIBLE_DUPLICATE");
                actionId = sql.queryForObject("""
                        insert into public.actuaciones(caso_id,fecha,descripcion,usuario_id)
                        values (?,?,?,?) returning id
                        """, Integer.class, proof.caseId(), data.date(), data.description(), proof.authorId());
            }
            String evidence = proof == null ? hash(source.origin() + "|RECHAZAR|" + generation + "|" + command.reason())
                    : proof.fingerprint();
            long eventId = sql.queryForObject("""
                    insert into historico7b.actuacion_pendiente_evento(origen,actor_id,accion,caso_id,actuacion_id,
                      evidencia,solicitud,acreditacion,generacion,autor_id,prueba_vinculo,prueba_autoria,motivo)
                    values (?,?,?,?,?,?,?,?,?,?,?,?,?) returning id
                    """, Long.class, source.origin(), scope.owner(), command.decision(), migrate ? proof.caseId() : null,
                    actionId, evidence, command.requestId(), command.proofId(), generation, migrate ? proof.authorId() : null,
                    proof == null ? null : proof.associationDigest(), proof == null ? null : proof.authorDigest(), command.reason());
            audit.crear(new AuditoriaDto(null, scope.owner(), "REVISAR_H2B", "historico7b.actuacion_pendiente_evento",
                    Math.toIntExact(eventId), null, Map.of("decision", command.decision(), "evidencia", evidence), null));
            var event = sql.queryForObject(EVENTS + " where id=?", EVENT, eventId).event();
            revalidate.run();
            if (!stamp.equals(continuity.stamp())) throw conflict("MIGRATION_CONTINUITY_CHANGED");
            return event;
        } catch (DataAccessException ex) {
            if (ex.getMostSpecificCause() instanceof SQLException cause && cause.getSQLState() != null
                    && Set.of("55P03", "40P01", "23505").contains(cause.getSQLState()))
                throw conflict("PENDING_CONFLICT");
            throw error(HttpStatus.SERVICE_UNAVAILABLE, "PENDING_RESULT_UNCONFIRMED");
        }
    }

    private static boolean valid(Command command) {
        if (command == null || command.requestId() == null || !command.confirmed()) return false;
        boolean hasProof = command.proofId() != null && command.fingerprint() != null && command.fingerprint().matches("[a-f0-9]{64}");
        if ("MIGRAR".equals(command.decision())) return hasProof && command.reason() == null;
        return "RECHAZAR".equals(command.decision()) && command.reason() != null && REASONS.contains(command.reason()) &&
                (hasProof || command.proofId() == null && command.fingerprint() == null);
    }

    private boolean resolved(String origin) {
        return Boolean.TRUE.equals(sql.queryForObject("""
                select exists(select 1 from historico7b.actuacion_pendiente_evento where origen=? and accion='MIGRAR')
                """, Boolean.class, origin));
    }

    private Proof proof(ReviewSource source, UUID generation) {
        if (source.caseOrigin() != null && source.summary().caseId() == null) return null;
        return sql.query("""
                select a.referencia,c.id,c.correlativo,s.codigo,u.id,u.nombre,a.prueba_vinculo,a.prueba_autoria,
                       c.version,u.version,s.id
                from historico7b.actuacion_acreditacion a
                join public.casos c on c.id=a.caso_id and c.version=a.caso_version and c.sucursal_id=a.sucursal_id
                join public.sucursales s on s.id=a.sucursal_id and s.codigo=a.codigo_sucursal
                join public.usuarios u on u.id=a.autor_id and u.version=a.autor_version
                where a.origen=? and a.generacion=? and (?::int is null or c.id=?)
                """, (row, index) -> {
                    var id = row.getObject(1, UUID.class);
                    var fingerprint = hash(String.join("|", "H2B-7E-1", source.origin(), generation.toString(),
                            id.toString(), row.getString(2), row.getString(3), row.getString(4), row.getString(5),
                            hash(row.getString(6)), row.getString(7), row.getString(8), row.getString(9),
                            row.getString(10), row.getString(11)));
                    return new Proof(id, row.getInt(2), row.getInt(3), row.getString(4), row.getInt(5),
                            row.getString(6), row.getString(7), row.getString(8), fingerprint);
                },
                source.origin(), generation, source.summary().caseId(), source.summary().caseId()).stream().findFirst().orElse(null);
    }

    private String blocker(ReviewSource source, Proof proof) {
        if ("POSSIBLE_DUPLICATE".equals(source.summary().reason())) return "PENDING_POSSIBLE_DUPLICATE";
        if (literal(source.source()) == null) return "PENDING_CONTENT_UNVERIFIED";
        if (proof == null) return source.summary().caseId() == null ? "PENDING_CASE_UNVERIFIED" : "PENDING_AUTHOR_UNVERIFIED";
        if (Boolean.TRUE.equals(sql.queryForObject("""
                select exists(select 1 from historico7b.actuacion_pendiente_evento
                where origen=? and accion='RECHAZAR' and prueba_vinculo=? and prueba_autoria=?)
                """, Boolean.class, source.origin(), proof.associationDigest(), proof.authorDigest()))) return "PENDING_PROOF_REJECTED";
        return null;
    }

    private static ActionData literal(HistoricalActionSource source) {
        var dateCell = source.date();
        var description = source.description();
        if (!"STRING".equals(description.type()) || description.text() == null || description.text().isBlank() ||
                description.text().indexOf(0) >= 0 || dateCell.text() == null) return null;
        LocalDate date;
        try {
            date = switch (dateCell.type()) {
                case "STRING" -> HistoricalWorkbookReader.literalDate(dateCell.text().strip());
                case "NUMERIC" -> HistoricalWorkbookReader.excelDate(Double.parseDouble(dateCell.text()),
                        dateCell.format() != null && DateUtil.isADateFormat(-1, dateCell.format()), source.date1904());
                default -> null;
            };
        } catch (java.time.DateTimeException | NumberFormatException ex) { return null; }
        return date == null || date.getYear() < 1 || date.getYear() > 9999 ? null : new ActionData(date, description.text().strip());
    }

    private static ResponseStatusException conflict(String code) { return error(HttpStatus.CONFLICT, code); }
    private static ResponseStatusException error(HttpStatus status, String code) { return new ResponseStatusException(status, code); }
}
