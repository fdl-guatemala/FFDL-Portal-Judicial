package com.ffdl.webjudicial.historico.dto;

import java.time.LocalDate;
import java.util.List;

/** Datos de diagnóstico en memoria. No registrar este objeto ni sus valores en logs. */
public record HistoricalReport(String snapshot, List<Case> cases, List<Action> actions, List<Issue> issues) {
    public HistoricalReport { cases = List.copyOf(cases); actions = List.copyOf(actions); issues = List.copyOf(issues); }
    /** Índices de hoja y fila Excel, ambos desde 1; cero indica nivel archivo. */
    public record Location(int sheet, int row) {}
    public enum Severity { WARNING, ERROR }
    public record Issue(Location location, Severity severity, String code) {}
    public record Case(String sourceId, Location location, String branch, String correlativo,
                       String expediente, String proceso, Integer linkedSheet) {}
    public record Action(String sourceId, String fingerprint, String caseSourceId,
                         Location location, LocalDate date, String description) {}
    public long linkedSheets() { return cases.stream().filter(c -> c.linkedSheet() != null).count(); }
    public long warnings() { return issues.stream().filter(i -> i.severity() == Severity.WARNING).count(); }
    public long errors() { return issues.stream().filter(i -> i.severity() == Severity.ERROR).count(); }
}
