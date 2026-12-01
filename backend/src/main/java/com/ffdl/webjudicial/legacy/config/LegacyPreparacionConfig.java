package com.ffdl.webjudicial.legacy.config;

import com.ffdl.webjudicial.auth.service.SesionService;
import com.ffdl.webjudicial.auth.service.VistaPreviaService;
import com.ffdl.webjudicial.legacy.repository.LegacyDisposicionRepository;
import com.ffdl.webjudicial.legacy.repository.LegacyEventoRepository;
import com.ffdl.webjudicial.legacy.repository.LegacyPreparacionRepository;
import com.ffdl.webjudicial.legacy.service.LegacyCapturaMapper;
import com.ffdl.webjudicial.legacy.service.LegacyDisposicionPermisos;
import com.ffdl.webjudicial.legacy.service.LegacyDisposicionService;
import com.ffdl.webjudicial.legacy.service.LegacyPreparacionAcceso;
import com.ffdl.webjudicial.legacy.service.LegacyPreparacionService;
import com.ffdl.webjudicial.legacy.service.LegacyPreviewStore;
import javax.sql.DataSource;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;

@Configuration(proxyBeanMethods = false)
@ConditionalOnProperty(name = {"legacy.preparacion.enabled", "legacy.preview.enabled"}, havingValue = "true")
public class LegacyPreparacionConfig {
    @Bean
    LegacyPreparacionAcceso legacyPreparacionAcceso(SesionService sesiones, VistaPreviaService contextos,
                                                   JdbcTemplate principal) {
        return new LegacyPreparacionAcceso(sesiones, contextos, principal);
    }

    @Bean
    LegacyDisposicionService legacyDisposicionService(LegacyPreparacionAcceso acceso, DataSource dataSource,
            ObjectProvider<LegacyDisposicionPermisos> permisos) {
        return new LegacyDisposicionService(acceso, permisos.getIfAvailable(() -> (actor, facultad, lote) -> false),
                new LegacyDisposicionRepository(dataSource));
    }

    @Bean
    @Profile("legacy-preparacion-lab")
    LegacyPreparacionService legacyPreparacionService(LegacyPreparacionAcceso acceso, LegacyPreviewStore vistas,
            @Qualifier(LegacyPreparacionConexionConfig.FUENTE) DataSource dataSource,
            @Qualifier(LegacyPreparacionConexionConfig.TRANSACCIONES) PlatformTransactionManager gestor) {
        return new LegacyPreparacionService(acceso, vistas, new LegacyCapturaMapper(),
                new LegacyPreparacionRepository(dataSource), new LegacyEventoRepository(dataSource), gestor);
    }
}
