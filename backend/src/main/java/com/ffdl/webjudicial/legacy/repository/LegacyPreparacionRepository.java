package com.ffdl.webjudicial.legacy.repository;

import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.dao.DataAccessException;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.jdbc.datasource.SingleConnectionDataSource;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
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
    private final DataSource dataSource;
    private final JsonMapper json = JsonMapper.builder().build();

    public LegacyPreparacionRepository(DataSource dataSource) {
        this.dataSource = dataSource;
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
        if (archivo.cartera()) return reservarCartera(propietario, archivo);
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
                ON CONFLICT (propietario_id, fuente, sha256) WHERE fuente <> 'CARTERA' DO NOTHING
                """, parametros);
        return sql.queryForObject("""
                SELECT id, estado, retener_hasta
                FROM legacy_privado.bloquear_lote_excel(:propietario, pg_catalog.decode(:sha,'hex'))
                """, parametros, (rs, row) -> new Lote(rs.getObject("id", UUID.class),
                        rs.getString("estado"), rs.getObject("retener_hasta", OffsetDateTime.class)));
    }

    public record Publicacion(int sucursalId, long version, UUID loteId, Long analisisId) {}

    public Publicacion publicacion(int sucursal) {
        return sql.query("""
                SELECT p.version, CASE WHEN l.estado='VIGENTE' AND l.retener_hasta > statement_timestamp()
                       THEN p.lote_id END AS lote_id,
                       CASE WHEN l.estado='VIGENTE' AND l.retener_hasta > statement_timestamp()
                       THEN p.analisis_id END AS analisis_id
                FROM public.legacy_publicacion_cartera p LEFT JOIN public.legacy_lote l ON l.id=p.lote_id
                WHERE p.sucursal_id=:sucursal
                """, Map.of("sucursal", sucursal), (r,n) -> new Publicacion(sucursal, r.getLong(1),
                        r.getObject(2, UUID.class), r.getObject(3, Long.class)))
                .stream().findFirst().orElse(new Publicacion(sucursal, 0, null, null));
    }

    public Publicacion bloquearPublicacion(int sucursal) {
        sql.update("INSERT INTO public.legacy_publicacion_cartera(sucursal_id) VALUES (:sucursal) ON CONFLICT DO NOTHING",
                Map.of("sucursal", sucursal));
        return sql.queryForObject("""
                SELECT version,lote_id,analisis_id FROM public.legacy_publicacion_cartera
                WHERE sucursal_id=:sucursal FOR UPDATE
                """, Map.of("sucursal", sucursal), (r,n) -> new Publicacion(sucursal, r.getLong(1),
                        r.getObject(2, UUID.class), r.getObject(3, Long.class)));
    }

    private Lote reservarCartera(int propietario, LegacyCaptura.Archivo archivo) {
        var p = new MapSqlParameterSource().addValue("id", UUID.randomUUID()).addValue("propietario", propietario)
                .addValue("sucursal", archivo.sucursalId()).addValue("sha", archivo.sha256()).addValue("bytes", archivo.bytes());
        sql.update("""
                WITH instante AS MATERIALIZED (SELECT clock_timestamp() AS inicio)
                INSERT INTO public.legacy_lote(id,propietario_id,fuente,sucursal_id,sha256,tamano_bytes,creado_en,retener_hasta)
                SELECT :id,:propietario,'CARTERA',:sucursal,decode(:sha,'hex'),:bytes,inicio,inicio+INTERVAL '2160 hours'
                FROM instante ON CONFLICT (sucursal_id,fuente,sha256) WHERE fuente='CARTERA' DO NOTHING
                """, p);
        return sql.queryForObject("""
                SELECT id,estado,retener_hasta FROM legacy_privado.bloquear_lote_cartera(:sucursal,
                    (SELECT id FROM public.legacy_lote
                     WHERE sucursal_id=:sucursal AND fuente='CARTERA' AND sha256=decode(:sha,'hex')))
                """, p, (r,n) -> new Lote(r.getObject(1, UUID.class), r.getString(2), r.getObject(3, OffsetDateTime.class)));
    }

    public void sustituirPublicacion(Publicacion anterior, UUID lote, long analisis) {
        sql.update("""
                UPDATE public.legacy_publicacion_cartera SET version=version+1,lote_id=:lote,analisis_id=:analisis
                WHERE sucursal_id=:sucursal AND version=:version
                """, Map.of("lote", lote, "analisis", analisis, "sucursal", anterior.sucursalId(), "version", anterior.version()));
    }

    public Lote candidato(int sucursal, UUID lote, long analisis) {
        return sql.query("""
                SELECT l.id,l.estado,l.retener_hasta FROM legacy_privado.bloquear_lote_cartera(:sucursal,:lote) l
                JOIN public.legacy_analisis a ON a.lote_id=l.id AND a.id=:analisis
                WHERE l.id=:lote
                AND a.archivo_valido AND NOT EXISTS (
                    SELECT 1 FROM public.legacy_incidencia i WHERE i.analisis_id=a.id
                    AND i.severidad='ERROR' AND i.clase='VALIDACION' AND i.codigo<>'DUPLICATE_OR_AMBIGUOUS_CODE')
                """, Map.of("sucursal", sucursal, "lote", lote, "analisis", analisis),
                (r,n) -> new Lote(r.getObject(1, UUID.class), r.getString(2), r.getObject(3, OffsetDateTime.class)))
                .stream().findFirst().orElse(null);
    }

    public record FilaCartera(int sucursalId, long version, UUID loteId, long analisisId, int fila,
                              String codigo, String original, String nombre, BigDecimal capVencid,
                              BigDecimal gaEnmora, BigDecimal gaVencido, BigDecimal intMorato,
                              OffsetDateTime retenerHasta) {
        @Override public String toString() { return "FilaCartera[reservada]"; }
    }

    private static final String BUSQUEDA_CARTERA = """
            SELECT p.sucursal_id,p.version,l.id AS lote_id,p.analisis_id,o.fila_excel,
                   o.cod_opera_normalizado,o.cod_opera_original,o.des_client,
                   o.cap_vencid,o.ga_enmora,o.ga_vencido,o.int_morato,l.retener_hasta
            FROM public.legacy_publicacion_cartera p
            JOIN public.legacy_lote l ON l.id=p.lote_id AND l.sucursal_id=p.sucursal_id AND l.fuente='CARTERA'
            JOIN public.legacy_analisis a ON a.id=p.analisis_id AND a.lote_id=l.id AND a.fuente='CARTERA'
            JOIN public.legacy_operacion_origen o ON o.analisis_id=a.id AND o.fuente='CARTERA'
            JOIN public.legacy_revision r ON r.analisis_id=o.analisis_id AND r.fila_excel=o.fila_excel
            WHERE p.sucursal_id=:sucursal AND o.cod_opera_normalizado=:codigo
              AND l.estado='VIGENTE' AND l.retener_hasta > statement_timestamp() AND a.archivo_valido
              AND o.validacion='ELIGIBLE' AND r.estado IN ('PENDIENTE','REVISADA')
              AND o.des_client IS NOT NULL AND btrim(o.des_client)<>'' AND char_length(o.des_client)<=150
              AND o.cap_vencid IS NOT NULL AND o.ga_enmora IS NOT NULL
              AND o.ga_vencido IS NOT NULL AND o.int_morato IS NOT NULL
              AND NOT EXISTS (SELECT 1 FROM public.legacy_operacion_origen otra
                  WHERE otra.analisis_id=o.analisis_id AND otra.cod_opera_normalizado=o.cod_opera_normalizado
                    AND otra.fila_excel<>o.fila_excel)
              AND NOT EXISTS (SELECT 1 FROM public.legacy_incidencia i
                  WHERE i.analisis_id=o.analisis_id AND i.fila_excel=o.fila_excel
                    AND (i.clase='BLOQUEO' OR i.severidad='ERROR'))
            """;

    public FilaCartera buscarCartera(int sucursal, String codigo) {
        return buscarCartera(sql, sucursal, codigo);
    }

    private FilaCartera buscarCartera(NamedParameterJdbcTemplate consulta, int sucursal, String codigo) {
        var filas = consulta.query(BUSQUEDA_CARTERA, Map.of("sucursal", sucursal, "codigo", codigo), (r,n) ->
                new FilaCartera(r.getInt("sucursal_id"),r.getLong("version"),r.getObject("lote_id",UUID.class),
                    r.getLong("analisis_id"),r.getInt("fila_excel"),r.getString("cod_opera_normalizado"),
                    r.getString("cod_opera_original"),r.getString("des_client"),r.getBigDecimal("cap_vencid"),
                    r.getBigDecimal("ga_enmora"),r.getBigDecimal("ga_vencido"),r.getBigDecimal("int_morato"),
                    r.getObject("retener_hasta",OffsetDateTime.class)));
        return filas.size()==1 ? filas.getFirst() : null;
    }

    /** Solo lectura financiera. Los bloqueos duran hasta completar la transacción judicial exterior. */
    public Proteccion protegerCartera() {
        if (!TransactionSynchronizationManager.isActualTransactionActive()
                || !TransactionSynchronizationManager.isSynchronizationActive())
            throw new IllegalStateException("La procedencia requiere una transacción judicial");
        for (var sync : TransactionSynchronizationManager.getSynchronizations())
            if (sync instanceof Proteccion p && p.repositorio == this) return p;
        try {
            var proteccion = new Proteccion(dataSource.getConnection());
            TransactionSynchronizationManager.registerSynchronization(proteccion);
            return proteccion;
        } catch (SQLException ex) { throw new DataAccessResourceFailureException("Conexión financiera no disponible"); }
    }

    public final class Proteccion implements TransactionSynchronization {
        private final LegacyPreparacionRepository repositorio = LegacyPreparacionRepository.this;
        private final java.sql.Connection conexion;
        private final NamedParameterJdbcTemplate consulta;
        private final List<Runnable> comprobaciones = new java.util.ArrayList<>();

        private Proteccion(java.sql.Connection conexion) throws SQLException {
            this.conexion=conexion;
            try {
                conexion.setAutoCommit(false);
                consulta=new NamedParameterJdbcTemplate(new SingleConnectionDataSource(conexion,true));
                consulta.getJdbcTemplate().execute("SET LOCAL lock_timeout='3s'");
                consulta.getJdbcTemplate().execute("SET LOCAL statement_timeout='8s'");
            } catch (SQLException | RuntimeException ex) { conexion.close(); throw ex; }
        }

        public FilaCartera bloquear(int sucursal, UUID lote, String codigo) {
            consulta.query("SELECT sucursal_id FROM public.legacy_publicacion_cartera WHERE sucursal_id=:sucursal FOR SHARE",
                    Map.of("sucursal",sucursal), (r,n) -> r.getInt(1));
            consulta.query("SELECT id FROM legacy_privado.bloquear_lote_cartera(:sucursal,:lote)",
                    Map.of("sucursal",sucursal,"lote",lote), (r,n) -> r.getObject(1,UUID.class));
            return buscarCartera(consulta,sucursal,codigo);
        }

        public void antesDeConfirmar(Runnable comprobacion) { comprobaciones.add(comprobacion); }
        @Override public void beforeCommit(boolean readOnly) {
            try { for (var c : comprobaciones) c.run(); }
            catch (DataAccessException ex) {
                throw new ResponseStatusException(
                        HttpStatus.SERVICE_UNAVAILABLE, "No se pudo revalidar la procedencia");
            }
        }
        @Override public void afterCompletion(int status) {
            // No hubo escrituras financieras; rollback libera los bloqueos incluso si falló la auditoría judicial.
            try { conexion.rollback(); } catch (SQLException ignored) { /* Cerrar también libera la transacción. */ }
            finally { try { conexion.close(); } catch (SQLException ignored) { /* Nunca registrar datos del driver. */ } }
        }
    }

    public record Analisis(long id, boolean nuevo) {}

    public Analisis guardarAnalisis(UUID lote, int actor, LegacyCaptura captura) {
        var a = captura.archivo();
        var c = captura.conteos();
        var p = new MapSqlParameterSource().addValue("lote", lote).addValue("actor", actor)
                .addValue("lector", a.lector()).addValue("reglas", a.reglas())
                .addValue("config", a.configuracion()).addValue("total", c.total())
                .addValue("e", c.carteraElegibles()).addValue("i", c.carteraInvalidas())
                .addValue("ve", c.vElegibles()).addValue("vi", c.vInvalidas())
                .addValue("fe", c.fExcluidas()).addValue("fi", c.fInvalidas())
                .addValue("ii", c.indicadorInvalido()).addValue("erroresF", json.writeValueAsString(captura.erroresF()))
                .addValue("erroresI", json.writeValueAsString(captura.erroresIndicador()));
        var existente = sql.query("""
                SELECT id FROM public.legacy_analisis WHERE lote_id=:lote AND version_lector=:lector
                AND version_reglas=:reglas AND huella_configuracion=decode(:config,'hex')
                """, p, (rs, row) -> rs.getLong(1));
        if (!existente.isEmpty()) return new Analisis(existente.getFirst(), false);
        // El bloqueo de lote EXCEL o de publicación CARTERA serializa los análisis.
        // EXCEL conserva la reserva del número 1 y su reproceso explícito.
        var insertado = sql.query(a.cartera() ? """
                INSERT INTO public.legacy_analisis(lote_id,fuente,numero,version_lector,version_reglas,
                    huella_configuracion,actor_id,archivo_valido,total_filas,filas_v_elegibles,filas_v_invalidas,
                    filas_f_excluidas,filas_f_invalidas,filas_indicador_invalido,filas_cartera_elegibles,filas_cartera_invalidas,
                    motivo_reproceso)
                SELECT :lote,'CARTERA',coalesce(max(numero),0)+1,:lector,:reglas,decode(:config,'hex'),:actor,true,
                    :total,0,0,0,0,0,:e,:i,'VERSION_LECTOR'
                FROM public.legacy_analisis WHERE lote_id=:lote RETURNING id
                """ : """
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
            if (captura.archivo().cartera()) guardarFilasCartera(analisis, captura);
            else sql.batchUpdate("""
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
                    VALUES (:analisis,:fila,:estado)
                    """, filas.stream().map(f -> fila(analisis, f.rowNumber()).addValue("estado",
                            captura.archivo().cartera() && f.review() == Review.PENDING_REVIEW ? "PENDIENTE" : "BLOQUEADA"))
                            .toArray(MapSqlParameterSource[]::new));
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

    private void guardarFilasCartera(long analisis, LegacyCaptura captura) {
        var parametros = captura.filas().stream().map(f -> {
            var p = fila(analisis, f.rowNumber()).addValue("validacion", f.validation().name())
                    .addValue("original", f.fields().get("cod_opera").original(), Types.VARCHAR)
                    .addValue("normalizado", f.normalizedCodOpera(), Types.VARCHAR)
                    .addValue("nombre", f.fields().get("des_client").value(), Types.VARCHAR);
            var presencia = new LinkedHashMap<String,String>();
            var literales = new LinkedHashMap<String,String>();
            f.fields().forEach((k,v) -> {
                presencia.put(k,v.presence().name());
                if (java.util.Set.of("cap_vencid","ga_enmora","ga_vencido","int_morato").contains(k)) {
                    p.addValue(k, v.value() == null ? null : new BigDecimal(v.value()), Types.NUMERIC);
                    if (v.original() != null) literales.put(k,v.original());
                }
            });
            return p.addValue("presencia", json.writeValueAsString(presencia))
                    .addValue("literales", json.writeValueAsString(literales));
        }).toArray(MapSqlParameterSource[]::new);
        sql.batchUpdate("""
                INSERT INTO public.legacy_operacion_origen(analisis_id,fila_excel,fuente,en_ejecuc,validacion,
                    cod_opera_original,cod_opera_normalizado,des_client,cap_vencid,ga_enmora,ga_vencido,int_morato,
                    presencia,literales_origen)
                VALUES (:analisis,:fila,'CARTERA',NULL,:validacion,:original,:normalizado,:nombre,
                    :cap_vencid,:ga_enmora,:ga_vencido,:int_morato,CAST(:presencia AS jsonb),CAST(:literales AS jsonb))
                """, parametros);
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
