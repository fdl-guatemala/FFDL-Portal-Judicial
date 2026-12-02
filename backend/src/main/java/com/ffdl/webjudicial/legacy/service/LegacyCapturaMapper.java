package com.ffdl.webjudicial.legacy.service;

import static com.ffdl.webjudicial.legacy.dto.LegacyPreview.*;

import com.ffdl.webjudicial.legacy.dto.LegacyReport;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

public final class LegacyCapturaMapper {
    public static final List<String> CAMPOS = List.of("cod_opera", "cod_regist", "codcre_mig", "des_client",
            "en_ejecuc", "mon_aproba", "cap_vencid", "cap_mora", "int_mora", "mor_actual",
            "total_mora", "monto_cuot", "fch_ultpag", "fch_evento");

    LegacyCaptura mapear(LegacyPreviewStore.Lot lote) {
        var resumen = lote.summary();
        if (lote.archivo() == null || !resumen.fileValid()) throw invalida();
        if (lote.archivo().cartera()) return mapearCartera(lote);
        int vElegibles = 0, vInvalidas = 0, fExcluidas = 0, fInvalidas = 0, indicadorInvalido = 0;
        var filas = new ArrayList<Operation>();
        var numeracion = new HashSet<Integer>();
        var erroresF = new HashMap<String, Integer>();
        var erroresIndicador = new HashMap<String, Integer>();
        for (var fila : lote.operations()) {
            if (!resumen.id().equals(fila.previewId()) || fila.rowNumber() < 2
                    || !numeracion.add(fila.rowNumber()) || fila.modality() != Modality.UNKNOWN)
                throw invalida();
            var indicador = fila.fields().get("en_ejecuc");
            if (indicador == null) throw invalida();
            boolean error = fila.issues().stream().anyMatch(i -> i.severity() == LegacyReport.Severity.ERROR);
            if (error != (fila.validation() == Validation.INVALID)) throw invalida();
            if ("V".equals(indicador.value())) {
                if (error) vInvalidas++;
                else if (fila.validation() == Validation.ELIGIBLE) vElegibles++;
                else throw invalida();
                validarCampos(fila);
                filas.add(fila);
            } else if ("F".equals(indicador.value())) {
                if (error) {
                    fInvalidas++;
                    agregarErrores(fila, erroresF);
                } else if (fila.validation() == Validation.EXCLUDED) fExcluidas++;
                else throw invalida();
            } else {
                if (!error) throw invalida();
                indicadorInvalido++;
                agregarErrores(fila, erroresIndicador);
            }
        }
        var conteos = new LegacyCaptura.Conteos(vElegibles, vInvalidas, fExcluidas, fInvalidas, indicadorInvalido);
        if (conteos.total() != resumen.totalRows() || vElegibles != resumen.eligible()
                || fExcluidas != resumen.excluded() || vInvalidas + fInvalidas + indicadorInvalido != resumen.invalid())
            throw invalida();
        return new LegacyCaptura(lote.archivo(), conteos, List.copyOf(filas), resumen.fileIssues(),
                Map.copyOf(erroresF), Map.copyOf(erroresIndicador));
    }

    private LegacyCaptura mapearCartera(LegacyPreviewStore.Lot lote) {
        var resumen = lote.summary();
        if (lote.archivo().sucursalId() == null || lote.operations().size() != resumen.totalRows()) throw invalida();
        int elegibles = 0, invalidas = 0;
        var numeracion = new HashSet<Integer>();
        for (var fila : lote.operations()) {
            if (!resumen.id().equals(fila.previewId()) || fila.rowNumber() < 2
                    || !numeracion.add(fila.rowNumber()) || fila.modality() != Modality.UNKNOWN
                    || !fila.fields().keySet().equals(new HashSet<>(LegacyValidator.CARTERA_COLUMNS))) throw invalida();
            boolean error = fila.issues().stream().anyMatch(i -> i.severity() == LegacyReport.Severity.ERROR);
            if (error != (fila.validation() == Validation.INVALID)) throw invalida();
            if (error) invalidas++; else elegibles++;
            for (var columna : LegacyValidator.CARTERA_COLUMNS) {
                var campo = fila.fields().get(columna);
                if ((campo.presence() == Presence.PRESENT || campo.presence() == Presence.EXPLICIT_ZERO)
                        != (campo.value() != null)) throw invalida();
                if (campo.value() != null && LegacyValidator.CARTERA_AMOUNTS.contains(columna)) {
                    try {
                        var importe = new BigDecimal(campo.value());
                        if ((importe.signum() == 0) != (campo.presence() == Presence.EXPLICIT_ZERO)) throw invalida();
                    } catch (NumberFormatException ex) { throw invalida(); }
                }
            }
        }
        if (elegibles != resumen.eligible() || invalidas != resumen.invalid() || resumen.excluded() != 0) throw invalida();
        return new LegacyCaptura(lote.archivo(), new LegacyCaptura.Conteos(0,0,0,0,0,elegibles,invalidas),
                lote.operations(), resumen.fileIssues(), Map.of(), Map.of());
    }

    private static void agregarErrores(Operation fila, Map<String, Integer> destino) {
        fila.issues().stream().filter(i -> i.severity() == LegacyReport.Severity.ERROR)
                .map(LegacyReport.Issue::code).distinct().forEach(codigo -> destino.merge(codigo, 1, Integer::sum));
    }

    private static void validarCampos(Operation fila) {
        for (String columna : CAMPOS) {
            var campo = fila.fields().get(columna);
            if (campo == null || campo.presence() == null) throw invalida();
            boolean importe = LegacyValidator.AMOUNTS.contains(columna);
            boolean fecha = LegacyValidator.DATES.contains(columna);
            String valor = campo.value();
            if ((campo.presence() == Presence.PRESENT || campo.presence() == Presence.EXPLICIT_ZERO)
                    != (valor != null)) throw invalida();
            if (campo.presence() == Presence.EXPLICIT_ZERO && !importe) throw invalida();
            if (valor == null) continue;
            try {
                if (importe) {
                    var decimal = new BigDecimal(valor);
                    if ((decimal.signum() == 0) != (campo.presence() == Presence.EXPLICIT_ZERO)) throw invalida();
                } else if (fecha) LocalDate.parse(valor);
            } catch (IllegalArgumentException | java.time.DateTimeException ex) {
                throw invalida();
            }
        }
    }

    private static ResponseStatusException invalida() {
        return new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY, "Captura legacy no válida");
    }
}
