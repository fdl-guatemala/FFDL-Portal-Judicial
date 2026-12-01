package com.ffdl.webjudicial.demandados.repository;

/** Equivalente SQL de CalculoFinanciero.total sobre los importes persistidos. */
public final class TotalFinancieroSql {
    private TotalFinancieroSql() {}

    public static final String DEMANDADO = "(d.saldo_sistema + d.gastos_cobranza + d.costas_procesales + d.edictos)";

    // Una suma vacía es cero. Una suma con un demandado desconocido queda en NULL.
    public static final String EXPEDIENTE =
            "(select case when count(*) = count(" + DEMANDADO + ") then coalesce(sum(" + DEMANDADO + "), 0) end "
                    + "from demandados d where d.caso_id = c.id)";
}
