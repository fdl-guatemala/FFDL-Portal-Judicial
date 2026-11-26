package com.ffdl.webjudicial.legacy.config;

import java.util.UUID;
import javax.sql.DataSource;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.server.ResponseStatusException;

@Configuration(proxyBeanMethods = false)
@LegacyPreparacionApiLaboratorio
public class LegacyPreparacionHttpConfig {
    public record DestinoVerificado(JdbcTemplate financiero, JdbcTemplate principal) {
        public void exigirBloqueoSeguro() {
            String rolPrincipal = principal.queryForObject("SELECT session_user", String.class);
            if (!LegacyPreparacionBloqueo.verificado(financiero, rolPrincipal))
                throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,
                        "Preparación financiera temporalmente no disponible");
        }
    }

    @Bean
    DestinoVerificado legacyPreparacionDestino(@Qualifier(LegacyPreparacionConexionConfig.FUENTE) DataSource fuente,
                                             DataSource principal) {
        return new DestinoVerificado(new JdbcTemplate(fuente), new JdbcTemplate(principal));
    }

    static void verificar(DataSource fuente, String base, int puerto, UUID testigo) {
        if (!Boolean.TRUE.equals(new JdbcTemplate(fuente).queryForObject("""
                    SELECT current_database()=?
                       AND inet_server_addr()='127.0.0.1'::inet AND inet_server_port()=?
                       AND current_setting('server_version_num')::int / 10000=17
                       AND session_user='legacy_writer' AND current_user=session_user
                       AND EXISTS (SELECT 1 FROM legacy_test.preparacion_api
                                   WHERE testigo=? AND iniciado_en=pg_postmaster_start_time())
                       AND EXISTS (
                           SELECT 1 FROM pg_roles r WHERE r.rolname=current_user AND r.rolcanlogin
                               AND NOT (rolsuper OR rolcreatedb OR rolcreaterole OR rolreplication OR rolbypassrls)
                               AND NOT EXISTS (SELECT 1 FROM pg_auth_members m WHERE m.member=r.oid))
                    """, Boolean.class, base, puerto, testigo)))
            throw new IllegalStateException(LegacyPreparacionConexionConfig.DESTINO_INVALIDO);
    }
}
