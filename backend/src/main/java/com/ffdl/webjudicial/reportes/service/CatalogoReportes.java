package com.ffdl.webjudicial.reportes.service;

import com.ffdl.webjudicial.auth.security.AccesoExpedientes.Alcance;
import com.ffdl.webjudicial.demandados.repository.TotalFinancieroSql;
import com.ffdl.webjudicial.reportes.dto.ReporteDto;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.function.Function;

final class CatalogoReportes {
    enum Tipo {
        TEXTO(String.class, "eq", "contiene"),
        ENTERO(Integer.class, "eq", "gte", "lte"),
        DECIMAL(BigDecimal.class, "eq", "gte", "lte"),
        FECHA(LocalDate.class, "eq", "gte", "lte"),
        FECHA_HORA(LocalDateTime.class, "eq", "gte", "lte"),
        BOOLEANO(Boolean.class, "eq");

        final Class<?> clase;
        final List<String> operadores;

        Tipo(Class<?> clase, String... operadores) {
            this.clase = clase;
            this.operadores = List.of(operadores);
        }
    }

    interface CampoElegible {
        String clave();
        String etiqueta();
        String expresion();
        Tipo tipo();
        boolean ordenable();
        default boolean admiteNulos() { return false; }
        default String encabezadoExcel() { return etiqueta(); }
    }

    record Campo(String clave, String etiqueta, String expresion, Tipo tipo, boolean ordenable)
            implements CampoElegible {
        ReporteDto.Columna dto() {
            return new ReporteDto.Columna(clave, etiqueta, tipo.name(), tipo.operadores, ordenable);
        }
    }

    record Entidad(String clave, String etiqueta, String desde, String id,
                   Function<Alcance, String> restriccion, List<Campo> campos) {
        ReporteDto.Entidad dto() {
            return new ReporteDto.Entidad(clave, etiqueta, campos.stream().map(Campo::dto).toList());
        }
    }

    private static final Campo SUCURSAL = campo("sucursal", "Código de sucursal", "s.codigo", Tipo.TEXTO);
    private static final Campo CORRELATIVO = campo("correlativo", "Correlativo", "c.correlativo", Tipo.ENTERO);

    static final String CATALOGOS_EXPEDIENTE = """
            left join estados e on e.id = c.estado_id
            left join juzgados j on j.id = c.juzgado_id
            left join oficiales o on o.id = c.oficial_id
            left join tipos_juicio tj on tj.id = c.tipo_juicio_id
            left join tipos_garantia tg on tg.id = c.tipo_garantia_id
            """;

    static final List<Entidad> ENTIDADES = List.of(
            new Entidad("expedientes", "Expedientes", """
                    casos c join sucursales s on s.id = c.sucursal_id
                    left join grupos g on g.id = c.grupo_id
                    """ + CATALOGOS_EXPEDIENTE, "c.id", alcance -> "", List.of(
                    SUCURSAL, CORRELATIVO,
                    campo("numeroExpediente", "Número de expediente", "c.no_expediente", Tipo.TEXTO),
                    campo("numeroProceso", "Número de proceso", "c.no_proceso", Tipo.TEXTO),
                    campo("numeroAsistenciaFinanciera", "Número de asistencia financiera", "c.no_asistencia_financiera", Tipo.TEXTO),
                    campo("codigoGrupo", "Código de grupo", "g.codigo", Tipo.TEXTO),
                    campo("estado", "Estado", "e.nombre", Tipo.TEXTO),
                    campo("juzgado", "Juzgado", "coalesce(j.nombre, c.juzgado)", Tipo.TEXTO),
                    campo("oficial", "Oficial", "o.nombre", Tipo.TEXTO),
                    campo("tipoJuicio", "Tipo de juicio", "tj.nombre", Tipo.TEXTO),
                    campo("tipoGarantia", "Tipo de garantía", "tg.nombre", Tipo.TEXTO),
                    campo("fechaTrasladoJuridico", "Fecha de traslado jurídico", "c.fecha_traslado_juridico", Tipo.FECHA),
                    campo("fechaPresentacionDemanda", "Fecha de presentación", "c.fecha_presentacion_demanda", Tipo.FECHA),
                    campo("totalACobrar", "Total a cobrar", TotalFinancieroSql.EXPEDIENTE, Tipo.DECIMAL),
                    campo("demandaPresentada", "Demanda presentada", "c.demanda_presentada", Tipo.BOOLEANO),
                    campo("conLugar", "Con lugar", "c.con_lugar", Tipo.BOOLEANO),
                    campo("oficiosEntregadosJuzgado", "Oficios entregados al juzgado", "c.oficios_entregados_juzgado", Tipo.BOOLEANO),
                    campo("oficiosBancosPresentados", "Oficios a bancos presentados", "c.oficios_bancos_presentados", Tipo.BOOLEANO),
                    campo("oficioSalarioPresentado", "Oficio de salario presentado", "c.oficio_salario_presentado", Tipo.BOOLEANO),
                    campo("cancelado", "Cancelado", "c.cancelado", Tipo.BOOLEANO),
                    campo("desistido", "Desistido", "c.desistido", Tipo.BOOLEANO),
                    campo("archivado", "Archivado", "c.archivado", Tipo.BOOLEANO),
                    campo("transaccion", "Transacción", "c.transaccion", Tipo.BOOLEANO),
                    campo("actualizadoEn", "Fecha de actualización", "c.actualizado_en", Tipo.FECHA_HORA))),
            new Entidad("demandados", "Demandados", """
                    demandados d join casos c on c.id = d.caso_id
                    join sucursales s on s.id = c.sucursal_id
                    """, "d.id", alcance -> "", List.of(
                    SUCURSAL, CORRELATIVO,
                    campo("nombre", "Nombre", "d.nombre", Tipo.TEXTO),
                    campo("montoDemanda", "Monto de demanda", "d.monto_demanda", Tipo.DECIMAL),
                    campo("capital", "Capital", "d.capital", Tipo.DECIMAL),
                    campo("gastosAdministrativos", "Gastos administrativos", "d.gastos_administrativos", Tipo.DECIMAL),
                    campo("mora", "Mora", "d.mora", Tipo.DECIMAL),
                    campo("saldoSistema", "Saldo del sistema", "d.saldo_sistema", Tipo.DECIMAL),
                    campo("gastosCobranza", "Gastos de cobranza", "d.gastos_cobranza", Tipo.DECIMAL),
                    campo("costasProcesales", "Costas procesales", "d.costas_procesales", Tipo.DECIMAL),
                    campo("edictos", "Edictos", "d.edictos", Tipo.DECIMAL),
                    campo("totalCobrar", "Total a cobrar", TotalFinancieroSql.DEMANDADO, Tipo.DECIMAL))),
            new Entidad("grupos", "Grupos", """
                    grupos g left join casos c on c.grupo_id = g.id
                    left join sucursales s on s.id = c.sucursal_id
                    """, "g.id", alcance -> alcance.admin() ? "" : "c.id is not null", List.of(
                    SUCURSAL, CORRELATIVO,
                    campo("codigo", "Código", "g.codigo", Tipo.TEXTO),
                    campo("nombre", "Nombre", "g.nombre", Tipo.TEXTO))),
            new Entidad("actuaciones", "Actuaciones", """
                    actuaciones a join casos c on c.id = a.caso_id
                    join sucursales s on s.id = c.sucursal_id
                    join usuarios u on u.id = a.usuario_id
                    """, "a.id", alcance -> asociacionValida("a"), List.of(
                    SUCURSAL, CORRELATIVO,
                    campo("fecha", "Fecha", "a.fecha", Tipo.FECHA),
                    campo("alcance", "Vínculo de la actuación", "case when a.demandado_id is null then 'EXPEDIENTE' else 'DEMANDADO' end", Tipo.TEXTO),
                    new Campo("descripcion", "Descripción", "a.descripcion", Tipo.TEXTO, false),
                    campo("autor", "Autor", "u.nombre", Tipo.TEXTO))),
            new Entidad("documentos", "Documentos", """
                    documentos doc join casos c on c.id = doc.caso_id
                    join sucursales s on s.id = c.sucursal_id
                    join categorias_documento cat on cat.id = doc.categoria_id
                    """, "doc.id", alcance -> asociacionValida("doc"), List.of(
                    SUCURSAL, CORRELATIVO,
                    campo("nombre", "Nombre", "doc.nombre", Tipo.TEXTO),
                    campo("categoria", "Categoría", "cat.nombre", Tipo.TEXTO),
                    campo("tipo", "Tipo", "doc.tipo", Tipo.TEXTO),
                    campo("tamanoBytes", "Tamaño en bytes", "doc.tamano_bytes", Tipo.ENTERO),
                    campo("subidoEn", "Fecha de carga", "doc.subido_en", Tipo.FECHA_HORA)))
    );

    private CatalogoReportes() {}

    private static Campo campo(String clave, String etiqueta, String expresion, Tipo tipo) {
        return new Campo(clave, etiqueta, expresion, tipo, true);
    }

    private static String asociacionValida(String alias) {
        return "(" + alias + ".demandado_id is null or exists (select 1 from demandados asociado where asociado.id = "
                + alias + ".demandado_id and asociado.caso_id = c.id))";
    }
}
