package com.ffdl.webjudicial.legacy.dto;

import java.time.Instant;
import java.util.UUID;
import com.ffdl.webjudicial.demandados.service.CalculoFinanciero.AsignacionCartera;

/** Importes textuales para conservar precisión sin imponer la representación monetaria judicial. */
public final class LegacyCartera {
    private LegacyCartera() {}
    public record Buscar(Integer sucursalId, String codOpera) {}
    public record Sugerencia(UUID procedenciaCartera, Instant expiresAt, String codOpera, String nombre,
                             String capVencid, String gaEnmora, String gaVencido, String intMorato,
                             ImportesSugeridos importesSugeridos) {
        @Override public String toString() { return "SugerenciaCartera[datos reservados]"; }
    }
    public record ImportesSugeridos(String versionAsignacion, String capital,
                                   String gastosAdministrativos, String mora) {
        public static ImportesSugeridos de(AsignacionCartera asignacion) {
            // Quita solo ceros no significativos para el formulario; nunca redondea.
            // Los cuatro originales de Sugerencia conservan su representación independiente.
            return new ImportesSugeridos(asignacion.version(),asignacion.capital().stripTrailingZeros().toPlainString(),
                    asignacion.gastosAdministrativos().stripTrailingZeros().toPlainString(),asignacion.mora().stripTrailingZeros().toPlainString());
        }
        @Override public String toString() { return "ImportesSugeridos[datos reservados]"; }
    }
    public record Origen(int sucursalId, long versionPublicacion, UUID loteId, long analisisId,
                         int filaExcel, String codOpera, String nombreOriginal, AsignacionCartera importesSugeridos) {
        @Override public String toString() { return "OrigenCartera[datos reservados]"; }
    }
}
