package com.ffdl.webjudicial.legacy.service;

import com.ffdl.webjudicial.legacy.dto.LegacyPreview.Operation;
import com.ffdl.webjudicial.legacy.dto.LegacyReport.Issue;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;

public record LegacyCaptura(Archivo archivo, Conteos conteos, List<Operation> filas,
                            List<Issue> incidenciasArchivo, Map<String, Integer> erroresF,
                            Map<String, Integer> erroresIndicador) {
    public record Archivo(String sha256, long bytes, String lector, String reglas, String configuracion) {}

    public record Conteos(int vElegibles, int vInvalidas, int fExcluidas, int fInvalidas, int indicadorInvalido) {
        public int total() { return vElegibles + vInvalidas + fExcluidas + fInvalidas + indicadorInvalido; }
    }

    public static String sha256(byte[] bytes) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException("SHA-256 no disponible", ex);
        }
    }
}
