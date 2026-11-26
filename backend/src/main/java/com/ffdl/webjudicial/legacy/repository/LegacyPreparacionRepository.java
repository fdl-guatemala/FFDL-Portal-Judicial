package com.ffdl.webjudicial.legacy.repository;

import static com.ffdl.webjudicial.legacy.dto.LegacyPreview.*;

import com.ffdl.webjudicial.legacy.dto.LegacyReport.Issue;
import com.ffdl.webjudicial.legacy.dto.LegacyPreparacionHttp;
import com.ffdl.webjudicial.legacy.service.LegacyCaptura;
import com.ffdl.webjudicial.legacy.service.LegacyCapturaMapper;
import java.math.BigDecimal;
import java.sql.Types;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import javax.sql.DataSource;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import tools.jackson.databind.json.JsonMapper;

public class LegacyPreparacionRepository {
    private static final String RESUMEN_LOTE = """
            SELECT l.id,l.fuente,l.creado_en,l.retener_hasta,
                   CASE WHEN l.estado='PURGADO' THEN 'PURGADO'
                        WHEN l.retener_hasta IS NULL THEN 'SIN_PLAZO'
                        WHEN l.estado='EXPIRADO' OR l.retener_hasta <= statement_timestamp() THEN 'EXPIRADO'
                        ELSE 'VIGENTE' END AS estado_efectivo,
                   a.numero,a.version_lector,a.version_reglas,a.total_filas,a.filas_v_elegibles,
                   a.filas_v_invalidas,a.filas_f_excluidas,a.filas_f_invalidas,a.filas_indicador_invalido
            FROM public.legacy_lote l
            LEFT JOIN LATERAL (
                SELECT numero,version_lector,version_reglas,total_filas,filas_v_elegibles,filas_v_invalidas,
                       filas_f_excluidas,filas_f_invalidas,filas_indicador_invalido
                FROM public.legacy_analisis
                WHERE lote_id=l.id AND l.estado='VIGENTE' AND l.retener_hasta > statement_timestamp()
                ORDER BY numero DESC LIMIT 1
            ) a ON true
            WHERE l.propietario_id=:propietario AND l.fuente='EXCEL'
            """;

    private final NamedParameterJdbcTemplate sql;
    private final JsonMapper json = JsonMapper.builder().build();

    public LegacyPreparacionRepository(DataSource dataSource) {
        sql = new NamedParameterJdbcTemplate(dataSource);
    }

    public record Lote(UUID id, String estado, OffsetDateTime retenerHasta) {}

    public long contarPropios(int propietario) {
        return sql.queryForObject("""
                SELECT count(*) FROM public.legacy_lote WHERE propietario_id=:propietario AND fuente='EXCEL'
                """, Map.of("propietario", propietario), Long.class);
    }

    public List<LegacyPreparacionHttp.Lote> listarPropios(int propietario, int size, long offset) {
        return sql.query(RESUMEN_LOTE + " ORDER BY l.creado_en DESC,l.id DESC LIMIT :size OFFSET :offset",
                Map.of("propietario", propietario, "size", size, "offset", offset),
                LegacyPreparacionRepository::resumen);
    }

    public LegacyPreparacionHttp.Lote buscarPropio(int propietario, UUID id) {
        return sql.query(RESUMEN_LOTE + " AND l.id=:id", Map.of("propietario", propietario, "id", id),
                LegacyPreparacionRepository::resumen).stream().findFirst().orElse(null);
    }

    private static LegacyPreparacionHttp.Lote resumen(ResultSet rs, int fila) throws SQLException {
        var estado = LegacyPreparacionHttp.Estado.valueOf(rs.getString("estado_efectivo"));
        Integer numero = rs.getObject("numero", Integer.class);
        var analisis = estado == LegacyPreparacionHttp.Estado.VIGENTE && numero != null
                ? new LegacyPreparacionHttp.Analisis(numero, rs.getString("version_lector"), rs.getString("version_reglas"),
                        new LegacyPreparacionHttp.Conteos(rs.getInt("total_filas"), rs.getInt("filas_v_elegibles"),
                                rs.getInt("filas_v_invalidas"), rs.getInt("filas_f_excluidas"),
                                rs.getInt("filas_f_invalidas"), rs.getInt("filas_indicador_invalido")))
                : null;
        return new LegacyPreparacionHttp.Lote(rs.getObject("id", UUID.class), rs.getString("fuente"),
                rs.getObject("creado_en", OffsetDateTime.class), rs.getObject("retener_hasta", OffsetDateTime.class),
                estado, analisis);
    }

    public boolean vigente(Lote lote) {
        return "VIGENTE".equals(lote.estado()) && lote.retenerHasta() != null
                && ahora().isBefore(lote.retenerHasta());
    }

    protected OffsetDateTime ahora() {
        return sql.getJdbcTemplate().queryForObject("SELECT clock_timestamp()",
                (rs, row) -> rs.getObject(1, OffsetDateTime.class));
    }

    public Lote reservarLote(int propietario, LegacyCaptura.Archivo archivo) {
        var parametros = new MapSqlParameterSource()
                .addValue("id", UUID.randomUUID()).addValue("propietario", propietario)
                .addValue("sha", archivo.sha256()).addValue("bytes", archivo.bytes());
        sql.update("""
                WITH instante AS MATERIALIZED (SELECT clock_timestamp() AS inicio)
                INSERT INTO public.legacy_lote
                    (id, propietario_id, fuente, sha256, tamano_bytes, creado_en, retener_hasta)
                SELECT :id, :propietario, 'EXCEL', decode(:sha,'hex'), :bytes,
                       inicio, inicio + INTERVAL '2160 hours'
                FROM instante
                ON CONFLICT (propietario_id, fuente, sha256) DO NOTHING
                """, parametros);
        return sql.queryForObject("""
                SELECT id, estado, retener_hasta
                FROM legacy_privado.bloquear_lote_excel(:propietario, pg_catalog.decode(:sha,'hex'))
                """, parametros, (rs, row) -> new Lote(rs.getObject("id", UUID.class),
                        rs.getString("estado"), rs.getObject("retener_hasta", OffsetDateTime.class)));
    }

    public record Analisis(long id, boolean nuevo) {}

    public Analisis guardarAnalisis(UUID lote, int actor, LegacyCaptura captura) {
        var a = captura.archivo();
        var c = captura.conteos();
        var p = new MapSqlParameterSource().addValue("lote", lote).addValue("actor", actor)
                .addValue("lector", a.lector()).addValue("reglas", a.reglas())
                .addValue("config", a.configuracion()).addValue("total", c.total())
                .addValue("ve", c.vElegibles()).addValue("vi", c.vInvalidas())
                .addValue("fe", c.fExcluidas()).addValue("fi", c.fInvalidas())
                .addValue("ii", c.indicadorInvalido()).addValue("erroresF", json.writeValueAsString(captura.erroresF()))
                .addValue("erroresI", json.writeValueAsString(captura.erroresIndicador()));
        var existente = sql.query("""
                SELECT id FROM public.legacy_analisis WHERE lote_id=:lote AND version_lector=:lector
                AND version_reglas=:reglas AND huella_configuracion=decode(:config,'hex')
                """, p, (rs, row) -> rs.getLong(1));
        if (!existente.isEmpty()) return new Analisis(existente.getFirst(), false);
        // El bloqueo del lote serializa los análisis. El número 1 reservado impide reprocesos en 3B.2.
        var insertado = sql.query("""
                INSERT INTO public.legacy_analisis
                    (lote_id,numero,version_lector,version_reglas,huella_configuracion,actor_id,archivo_valido,
                     total_filas,filas_v_elegibles,filas_v_invalidas,filas_f_excluidas,filas_f_invalidas,
                     filas_indicador_invalido,errores_f,errores_indicador_invalido)
                VALUES (:lote,1,:lector,:reglas,decode(:config,'hex'),:actor,true,:total,:ve,:vi,:fe,:fi,:ii,
                        CAST(:erroresF AS jsonb),CAST(:erroresI AS jsonb))
                ON CONFLICT (lote_id,numero) DO NOTHING RETURNING id
                """, p, (rs, row) -> rs.getLong(1));
        return insertado.isEmpty() ? null : new Analisis(insertado.getFirst(), true);
    }

    public void guardarDetalle(long analisis, LegacyCaptura captura) {
        var filas = captura.filas();
        if (!filas.isEmpty()) {
            sql.batchUpdate("""
                    INSERT INTO public.legacy_operacion_origen
                       (analisis_id,fila_excel,validacion,cod_opera_original,cod_opera_normalizado,
                        cod_regist,codcre_mig,des_client,mon_aproba,cap_vencid,cap_mora,int_mora,mor_actual,
                        total_mora,monto_cuot,fch_ultpag,fch_evento,presencia,literales_origen)
                    VALUES (:analisis,:fila,:validacion,:original,:normalizado,:cod_regist,:codcre_mig,:des_client,
                        :mon_aproba,:cap_vencid,:cap_mora,:int_mora,:mor_actual,:total_mora,:monto_cuot,
                        :fch_ultpag,:fch_evento,CAST(:presencia AS jsonb),CAST(:literales AS jsonb))
                    """, filas.stream().map(f -> parametrosOperacion(analisis, f)).toArray(MapSqlParameterSource[]::new));
            sql.batchUpdate("""
                    INSERT INTO public.legacy_revision (analisis_id,fila_excel,estado)
                    VALUES (:analisis,:fila,'BLOQUEADA')
                    """, filas.stream().map(f -> fila(analisis, f.rowNumber())).toArray(MapSqlParameterSource[]::new));
        }
        var incidencias = new java.util.ArrayList<MapSqlParameterSource>();
        captura.incidenciasArchivo().forEach(i -> incidencias.add(incidencia(analisis, null, i)));
        for (var registro : filas) {
            registro.issues().forEach(i -> incidencias.add(incidencia(analisis, registro.rowNumber(), i)));
            registro.blockingReasons().forEach(b -> incidencias.add(fila(analisis, registro.rowNumber())
                    .addValue("clase", "BLOQUEO").addValue("severidad", "ERROR")
                    .addValue("columna", null, Types.VARCHAR).addValue("codigo", b.name())));
        }
        if (!incidencias.isEmpty()) sql.batchUpdate("""
                INSERT INTO public.legacy_incidencia (analisis_id,fila_excel,clase,severidad,columna,codigo)
                VALUES (:analisis,:fila,:clase,:severidad,:columna,:codigo)
                """, incidencias.toArray(MapSqlParameterSource[]::new));
    }

    private MapSqlParameterSource parametrosOperacion(long analisis, Operation f) {
        var p = fila(analisis, f.rowNumber()).addValue("validacion", f.validation().name())
                .addValue("original", f.fields().get("cod_opera").original(), Types.VARCHAR)
                .addValue("normalizado", f.normalizedCodOpera(), Types.VARCHAR);
        Map<String, String> presencia = new LinkedHashMap<>();
        Map<String, String> literales = new LinkedHashMap<>();
        for (String campo : LegacyCapturaMapper.CAMPOS) {
            var dato = f.fields().get(campo);
            presencia.put(campo, dato.presence().name());
            switch (campo) {
                case "mon_aproba", "cap_vencid", "cap_mora", "int_mora", "mor_actual", "total_mora", "monto_cuot" ->
                    p.addValue(campo, dato.value() == null ? null : new BigDecimal(dato.value()), Types.NUMERIC);
                case "fch_ultpag", "fch_evento" ->
                    p.addValue(campo, dato.value() == null ? null : LocalDate.parse(dato.value()), Types.DATE);
                case "cod_regist", "codcre_mig" -> p.addValue(campo, dato.original(), Types.VARCHAR);
                case "des_client" -> p.addValue(campo, dato.value(), Types.VARCHAR);
                default -> { continue; }
            }
            if (dato.original() != null && !dato.original().equals(dato.value())
                    && !campo.equals("des_client") && !campo.startsWith("cod"))
                literales.put(campo, dato.original());
        }
        return p.addValue("presencia", json.writeValueAsString(presencia))
                .addValue("literales", json.writeValueAsString(literales));
    }

    private static MapSqlParameterSource fila(long analisis, Integer fila) {
        return new MapSqlParameterSource().addValue("analisis", analisis).addValue("fila", fila, Types.INTEGER);
    }

    private static MapSqlParameterSource incidencia(long analisis, Integer fila, Issue i) {
        return fila(analisis, fila).addValue("clase", "VALIDACION").addValue("severidad", i.severity().name())
                .addValue("columna", i.column().isEmpty() ? null : i.column(), Types.VARCHAR)
                .addValue("codigo", i.code());
    }
}
