package com.ffdl.webjudicial.historico.service;

import static com.ffdl.webjudicial.historico.dto.HistoricalPlanningInputs.hash;

import com.ffdl.webjudicial.demandados.service.CalculoFinanciero;
import com.ffdl.webjudicial.historico.dto.HistoricalDistributionReport.CaseDistribution;
import com.ffdl.webjudicial.historico.dto.HistoricalDistributionReport.Member;
import com.ffdl.webjudicial.historico.service.HistoricalIndividualBalance.Base;
import java.math.BigDecimal;
import java.util.*;
import java.util.stream.Collectors;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.server.ResponseStatusException;

/** Uses only server-side accreditation of individual bases. H2A's simulated shares are used for singletons only. */
final class HistoricalMigrationParties {
    private static final Map<Base, String> COMPONENTS = Map.of(Base.CAPITAL, "capital", Base.ADMINISTRATIVOS,
            "administrativos", Base.MORA, "mora", Base.COBRANZA, "cobranza", Base.COSTAS, "costas", Base.EDICTOS, "edictos");
    private final JdbcTemplate sql;

    HistoricalMigrationParties(JdbcTemplate sql) { this.sql = sql; }

    record Party(String origin, String name, Map<String, BigDecimal> amounts, BigDecimal balance, String evidence) {
        @Override public String toString() { return "Party[redacted]"; }
    }
    record Proof(UUID generation, int branch, String list, String evidence, String decision,
                 String groupCode, Integer groupId, String groupEvidence) {}
    private record CertifiedMember(int order, String identity, String evidence, Map<Base, BigDecimal> bases, BigDecimal claim) {}

    boolean installed() {
        return Boolean.TRUE.equals(sql.queryForObject("select to_regclass('historico7b.unidad_acreditada') is not null", Boolean.class));
    }

    Proof proof(String origin) {
        return sql.query("""
                select generacion,sucursal_id,lista,evidencia,decision,grupo_codigo,grupo_id,prueba_grupo
                from historico7b.unidad_acreditada where origen=?
                """, (row, i) -> new Proof(row.getObject(1, UUID.class), row.getInt(2), row.getString(3), row.getString(4),
                row.getString(5), row.getString(6), row.getObject(7, Integer.class), row.getString(8)), origin)
                .stream().findFirst().orElse(null);
    }

    static boolean matches(Proof proof, UUID generation, Integer branch, String origin, CaseDistribution source) {
        if (source == null || !"CONFIRMED".equals(source.parties().state())) return false;
        var location = source.parties().evidenceLocation();
        String list = hash(origin + ":parties:" + location.sheet() + ":" + location.row() + "\0" +
                source.parties().members().stream().map(Member::name).collect(Collectors.joining("\0")));
        return proof.generation().equals(generation) && Objects.equals(proof.branch(), branch) && proof.list().equals(list);
    }

    List<Party> assess(String origin, CaseDistribution source, Proof proof, List<String> blockers) {
        if (!checkDistribution(source, blockers)) return List.of();
        var members = source.parties().members();
        if (proof == null) {
            if (members.size() != 1) {
                blockers.add("INDIVIDUAL_PARTY_EVIDENCE_REQUIRED");
                return List.of();
            }
            var values = source.shares().stream().collect(Collectors.toUnmodifiableMap(share -> share.component(), share -> share.amount()));
            return List.of(new Party(partyOrigin(origin, members.getFirst()), members.getFirst().name(), values,
                    source.balances().getFirst().saldo(), null));
        }
        var rows = sql.query("""
                select orden,identidad,evidencia,capital,administrativos,mora,cobranza,costas,edictos,monto_demanda
                from historico7b.integrante_acreditado where caso_origen=? order by orden
                """, (row, i) -> new CertifiedMember(row.getInt(1), row.getString(2), row.getString(3),
                Map.of(Base.CAPITAL, row.getBigDecimal(4), Base.ADMINISTRATIVOS, row.getBigDecimal(5),
                        Base.MORA, row.getBigDecimal(6), Base.COBRANZA, row.getBigDecimal(7),
                        Base.COSTAS, row.getBigDecimal(8), Base.EDICTOS, row.getBigDecimal(9)), row.getBigDecimal(10)), origin);
        if (!rows.stream().map(CertifiedMember::order).toList().equals(members.stream().map(Member::sourceOrder).toList())) {
            blockers.add("INDIVIDUAL_PARTY_SET_UNVERIFIED");
            return List.of();
        }
        if (rows.stream().map(CertifiedMember::identity).distinct().count() != members.size()) {
            blockers.add("DUPLICATE_PARTY_IDENTITY");
            return List.of();
        }
        var totals = new HashMap<String, BigDecimal>();
        var parties = new ArrayList<Party>();
        var calculator = new HistoricalIndividualBalance();
        for (int i = 0; i < members.size(); i++) {
            var member = members.get(i);
            var row = rows.get(i);
            var balance = calculator.assess(true, row.bases());
            if (!balance.calculable() || !validClaim(row.claim())) {
                blockers.add("INDIVIDUAL_AMOUNTS_INVALID");
                return List.of();
            }
            var amounts = new TreeMap<String, BigDecimal>();
            COMPONENTS.forEach((base, component) -> {
                var amount = row.bases().get(base);
                amounts.put(component, amount);
                totals.merge(component, amount, BigDecimal::add);
            });
            if (row.claim() != null) amounts.put("reference_claim", row.claim());
            parties.add(new Party(partyOrigin(origin, member), member.name(), Collections.unmodifiableMap(amounts),
                    balance.calculated().saldoSistema(), hash(row.identity() + row.evidence())));
        }
        if (source.components().stream().filter(amount -> !"reference_claim".equals(amount.component()))
                .anyMatch(amount -> amount.normalized().compareTo(totals.get(amount.component())) != 0)) {
            blockers.add("INDIVIDUAL_AMOUNTS_CONTRADICT_CASE");
            return List.of();
        }
        return List.copyOf(parties);
    }

    static boolean checkDistribution(CaseDistribution source, List<String> blockers) {
        if (source != null && "CONFIRMED".equals(source.parties().state()) && "PROPOSED".equals(source.state())) return true;
        blockers.add("PARTY_OR_AMOUNTS_UNVERIFIED");
        if (source != null) source.causes().stream().filter(cause -> !cause.startsWith("DRY_RUN_ONLY_"))
                .forEach(blockers::add);
        return false;
    }

    void checkGroup(Proof proof, long claims, List<String> blockers) {
        if ("GRUPO_PENDIENTE".equals(proof.decision())) blockers.add("GROUP_RULE_OR_EVIDENCE_REQUIRED");
        if (proof.groupCode() == null) return;
        if (claims > 1) blockers.add("GROUP_SOURCE_CONFLICT");
        var existing = sql.query("""
                select g.id, exists(select 1 from public.casos c where c.grupo_id=g.id)
                from public.grupos g where g.codigo=?
                """, (row, i) -> new Group(row.getInt(1), row.getBoolean(2)), proof.groupCode());
        if ("GRUPO_NUEVO".equals(proof.decision())) {
            if (!existing.isEmpty()) blockers.add("GROUP_CODE_CONFLICT");
        } else if (existing.isEmpty() || !Objects.equals(existing.getFirst().id(), proof.groupId()) || existing.getFirst().assigned()) {
            blockers.add("GROUP_DESTINATION_UNVERIFIED_OR_ASSIGNED");
        }
    }

    boolean originsExist(List<Party> parties) {
        if (parties.isEmpty()) return false;
        var keys = parties.stream().map(Party::origin).toArray(String[]::new);
        return Boolean.TRUE.equals(sql.queryForObject("""
                select exists (select 1 from historico7b.demandado_importado where origen=any(?::char(64)[]))
                    or exists (select 1 from public.demandados where referencia_origen=any(?::text[]))
                """, Boolean.class, keys, keys));
    }

    private record Group(int id, boolean assigned) {}

    private static boolean validClaim(BigDecimal claim) {
        try {
            if (claim != null) CalculoFinanciero.base(claim);
            return true;
        } catch (ResponseStatusException e) {
            return false;
        }
    }

    private static String partyOrigin(String origin, Member member) { return hash(origin + ":party:" + member.sourceOrder()); }
}
