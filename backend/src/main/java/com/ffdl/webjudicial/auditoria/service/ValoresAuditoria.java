package com.ffdl.webjudicial.auditoria.service;

import java.math.BigDecimal;
import java.util.Map;
import java.util.Objects;

/** Comparar importes por valor, no por escala, sin alterar los datos historicos. */
public final class ValoresAuditoria {
    private ValoresAuditoria() {}

    public static boolean iguales(Map<String, Object> anterior, Map<String, Object> nuevo) {
        return anterior.keySet().equals(nuevo.keySet()) && anterior.entrySet().stream().allMatch(e -> {
            Object valor = nuevo.get(e.getKey());
            return e.getValue() instanceof BigDecimal a && valor instanceof BigDecimal b
                    ? a.compareTo(b) == 0 : Objects.equals(e.getValue(), valor);
        });
    }
}
