package com.ffdl.webjudicial.support;

import com.ffdl.webjudicial.auth.config.AdminBootstrap;
import com.ffdl.webjudicial.dev.DevSeed;
import javax.sql.DataSource;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationContext;
import org.springframework.core.env.Environment;
import org.springframework.test.context.ActiveProfiles;
import static org.assertj.core.api.Assertions.*;

// Incluso una configuracion local accidental debe quedar neutralizada en el classpath de test.
@SpringBootTest(properties = {"spring.datasource.url=jdbc:postgresql://127.0.0.1:1/forbidden",
        "app.security.bootstrap.enabled=true", "app.dev.seed.enabled=true"})
@ActiveProfiles("dev")
class TestDatabaseConfigurationTests {
    @Autowired DataSource dataSource;
    @Autowired Environment environment;
    @Autowired ApplicationContext context;

    @Test
    void contextoUsaPostgresTemporalSinRunnersNiDatosDeDesarrollo() throws Exception {
        assertThat(environment.getActiveProfiles()).containsExactly("test");
        assertThat(context.getBeansOfType(AdminBootstrap.class)).isEmpty();
        assertThat(context.getBeansOfType(DevSeed.class)).isEmpty();
        try (var connection = dataSource.getConnection(); var statement = connection.createStatement()) {
            assertThat(connection.getMetaData().getDatabaseProductName()).isEqualTo("PostgreSQL");
            assertThat(connection.getMetaData().getURL()).isEqualTo(environment.getProperty("spring.datasource.url"));
            assertThat(connection.getCatalog()).isEqualTo("webjudicial_test");
            try (var result = statement.executeQuery("select count(*) from roles")) {
                assertThat(result.next()).isTrue();
                assertThat(result.getInt(1)).isEqualTo(7);
            }
            try (var result = statement.executeQuery("select count(*) from casos")) {
                assertThat(result.next()).isTrue();
                assertThat(result.getInt(1)).isZero();
            }
        }
    }
}
