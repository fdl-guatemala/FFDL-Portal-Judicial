package com.ffdl.webjudicial.legacy.service;

import com.ffdl.webjudicial.legacy.dto.LegacyReport;
import com.ffdl.webjudicial.legacy.dto.LegacyReport.Issue;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.time.format.DateTimeFormatter;
import java.time.format.ResolverStyle;
import java.util.*;
import static com.ffdl.webjudicial.legacy.dto.LegacyReport.Severity.*;

/** Contrato independiente de Excel, HTTP, JDBC y entidades judiciales. */
public final class LegacyValidator {
    private final boolean checkFinancialTotals;
    public LegacyValidator() { this(false); }
    public LegacyValidator(boolean checkFinancialTotals) { this.checkFinancialTotals = checkFinancialTotals; }

    public static BigDecimal amount(String value) {
        String normalized = value.strip();
        if (!normalized.matches("[+-]?\\d+([.,]\\d+)?")) throw new NumberFormatException();
        return new BigDecimal(normalized.replace(',', '.'));
    }
    public static boolean absentDate(String value) {
        return Set.of("", "--", "//", "00/00/0000").contains(value.replaceAll("[\\s\\u00a0]", ""));
    }
    public static LocalDate date(String value) {
        if (value.matches("\\d{4}-\\d{2}-\\d{2}") && !value.startsWith("0000")) return LocalDate.parse(value);
        if (!value.matches("\\d{1,2}/\\d{1,2}/\\d{4}") || value.endsWith("/0000"))
            throw new DateTimeParseException("format", "", 0);
        return LocalDate.parse(value, DateTimeFormatter.ofPattern("M/d/uuuu", Locale.ROOT).withResolverStyle(ResolverStyle.STRICT));
    }
    public static final List<String> COLUMNS = List.of("cod_regist", "des_regist", "des_client",
            "cod_opera", "des_tipgar", "mon_aproba", "cap_vencid", "cap_mora", "int_mora",
            "mor_actual", "total_mora", "dmor_actua", "des_fondo", "monto_cuot", "diapag_cuo",
            "fch_ultpag", "en_ejecuc", "codcre_mig", "fch_evento", "det_evento");
    public static final Set<String> AMOUNTS = Set.of("mon_aproba", "cap_vencid", "cap_mora",
            "int_mora", "mor_actual", "total_mora", "monto_cuot");
    static final List<String> CARTERA_COLUMNS = List.of("cod_opera", "des_client",
            "cap_vencid", "ga_enmora", "ga_vencido", "int_morato");
    static final Set<String> CARTERA_AMOUNTS = Set.of("cap_vencid", "ga_enmora", "ga_vencido", "int_morato");
    public static final Set<String> DATES = Set.of("fch_ultpag", "fch_evento");
    public record Record(int row, Map<String, String> values) {
        public Record { values = Map.copyOf(values); }
        String value(String column) { return values.getOrDefault(column, "").strip(); }
    }

    static String operationKey(String value) {
        return value.strip().toUpperCase(Locale.ROOT);
    }

    public LegacyReport validate(List<Record> rows, List<Issue> initialIssues) {
        return validate(rows, initialIssues, false);
    }

    LegacyReport validateCartera(List<Record> rows, List<Issue> initialIssues) {
        return validate(rows, initialIssues, true);
    }

    private LegacyReport validate(List<Record> rows, List<Issue> initialIssues, boolean cartera) {
        var issues = new ArrayList<>(initialIssues);
        var codes = new HashMap<String, List<Integer>>();
        for (var row : rows) {
            String value = row.value("cod_opera");
            if (value.isEmpty()) issues.add(new Issue(row.row(), "cod_opera", ERROR, "CREDIT_ID_MISSING"));
            else codes.computeIfAbsent(operationKey(value), k -> new ArrayList<>()).add(row.row());
        }
        codes.values().stream().filter(group -> group.size() > 1).forEach(group ->
                group.forEach(row -> issues.add(new Issue(row, "cod_opera", ERROR, "DUPLICATE_OR_AMBIGUOUS_CODE"))));
        var amountColumns = cartera ? CARTERA_AMOUNTS : AMOUNTS;
        var dateColumns = cartera ? Set.<String>of() : DATES;
        for (var row : rows) {
            var amounts = new HashMap<String, BigDecimal>();
            if (!cartera && !Set.of("V", "F").contains(row.value("en_ejecuc")))
                issues.add(new Issue(row.row(), "en_ejecuc", ERROR, "EXECUTION_FLAG_INVALID"));
            for (String column : amountColumns) {
                String value = row.value(column);
                if (value.isEmpty()) issues.add(new Issue(row.row(), column, WARNING, "AMOUNT_MISSING"));
                else {
                    try {
                        amounts.put(column, amount(value));
                    } catch (NumberFormatException e) {
                        issues.add(new Issue(row.row(), column, ERROR, "AMOUNT_INVALID"));
                    }
                }
            }
            for (String column : dateColumns) {
                String value = row.value(column);
                if (absentDate(value)) issues.add(new Issue(row.row(), column, WARNING, "DATE_MISSING"));
                else {
                    try {
                        date(value);
                    } catch (DateTimeParseException e) {
                        issues.add(new Issue(row.row(), column, ERROR, "DATE_INVALID"));
                    }
                }
            }
            if (!cartera && checkFinancialTotals) {
                var fields = List.of("total_mora", "cap_mora", "int_mora", "mor_actual");
                boolean usable = amounts.keySet().containsAll(fields);
                if (usable) {
                    BigDecimal sum = amounts.get("cap_mora").add(amounts.get("int_mora")).add(amounts.get("mor_actual"));
                    if (amounts.get("total_mora").compareTo(sum) != 0)
                        issues.add(new Issue(row.row(), "total_mora", WARNING, "FINANCIAL_TOTAL_DIFFERENCE"));
                }
            }
        }
        Set<Integer> invalid = new HashSet<>();
        issues.stream().filter(i -> i.row() > 0 && i.severity() == ERROR).forEach(i -> invalid.add(i.row()));
        int eligible = 0, excluded = 0;
        for (var row : rows) {
            if (invalid.contains(row.row())) continue;
            if (cartera || row.value("en_ejecuc").equals("V")) eligible++;
            else excluded++;
        }
        return new LegacyReport(rows.size(), eligible, excluded, invalid.size(), issues);
    }
}
