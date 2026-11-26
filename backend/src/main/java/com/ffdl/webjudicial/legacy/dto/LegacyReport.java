package com.ffdl.webjudicial.legacy.dto;

import java.util.List;

/** Reporte deliberadamente sin nombres, identificadores ni valores del archivo. */
public record LegacyReport(int totalRows, int eligible, int excluded, int invalid,
                           List<Issue> issues) {
    public LegacyReport { issues = List.copyOf(issues); }
    public enum Severity { WARNING, ERROR }
    /** row=0 indica un problema del archivo o de sus encabezados. */
    public record Issue(int row, String column, Severity severity, String code) {}
    public long warnings() { return issues.stream().filter(i -> i.severity() == Severity.WARNING).count(); }
    public boolean fileValid() { return issues.stream().noneMatch(i -> i.row() == 0 && i.severity() == Severity.ERROR); }
    public static LegacyReport fileError(String code) {
        return new LegacyReport(0, 0, 0, 0, List.of(new Issue(0, "", Severity.ERROR, code)));
    }
}
