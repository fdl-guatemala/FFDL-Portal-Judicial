package com.ffdl.webjudicial.support;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.mock.env.MockEnvironment;
import org.testcontainers.postgresql.PostgreSQLContainer;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

class IsolatedPostgresTests {
    private final PostgreSQLContainer postgres = mock(PostgreSQLContainer.class);

    private MockEnvironment validEnvironment() {
        when(postgres.getJdbcUrl()).thenReturn("jdbc:postgresql://localhost:49152/webjudicial_test");
        when(postgres.getUsername()).thenReturn("test-user");
        when(postgres.getPassword()).thenReturn("ephemeral-password");
        MockEnvironment environment = new MockEnvironment();
        environment.setActiveProfiles("test");
        return environment.withProperty("spring.datasource.url", postgres.getJdbcUrl())
                .withProperty("spring.datasource.hikari.jdbc-url", postgres.getJdbcUrl())
                .withProperty("spring.datasource.username", postgres.getUsername())
                .withProperty("spring.datasource.password", postgres.getPassword())
                .withProperty("spring.datasource.jndi-name", "false")
                .withProperty("app.security.bootstrap.enabled", "false")
                .withProperty("app.dev.seed.enabled", "false")
                .withProperty("app.security.session.local-http", "false")
                .withProperty("spring.flyway.enabled", "false")
                .withProperty("spring.sql.init.mode", "never")
                .withProperty("spring.jpa.hibernate.ddl-auto", "validate");
    }

    @Test
    void aceptaSoloLaConexionDelContenedorConInicializadoresApagados() {
        assertThatCode(() -> IsolatedPostgresInitializer.verify(validEnvironment(), postgres)).doesNotThrowAnyException();
    }

    @ParameterizedTest
    @CsvSource({"spring.datasource.url,jdbc:postgresql://localhost:5433/webjudicial",
            "spring.datasource.hikari.jdbc-url,jdbc:postgresql://localhost:5433/webjudicial",
            "spring.datasource.username,external", "spring.datasource.password,external",
            "spring.datasource.jndi-name,jdbc/external", "app.security.bootstrap.enabled,true",
            "app.dev.seed.enabled,true", "app.security.session.local-http,true", "spring.flyway.enabled,true",
            "spring.sql.init.mode,always", "spring.jpa.hibernate.ddl-auto,create"})
    void bloqueaCambiosQueRompenElAislamiento(String property, String value) {
        var environment = validEnvironment().withProperty(property, value);
        assertThatIllegalStateException().isThrownBy(() -> IsolatedPostgresInitializer.verify(environment, postgres));
    }

    @Test
    void rechazaPerfilesDeDesarrolloOProduccion() {
        var environment = validEnvironment();
        environment.setActiveProfiles("dev", "prod");
        assertThatIllegalStateException().isThrownBy(() -> IsolatedPostgresInitializer.verify(environment, postgres));
    }
}
