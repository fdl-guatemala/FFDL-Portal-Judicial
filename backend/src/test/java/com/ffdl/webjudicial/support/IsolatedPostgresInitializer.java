package com.ffdl.webjudicial.support;

import java.security.SecureRandom;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import org.springframework.context.ApplicationContextInitializer;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.core.Ordered;
import org.springframework.core.env.Environment;
import org.springframework.core.env.MapPropertySource;
import org.testcontainers.postgresql.PostgreSQLContainer;

/** Solo existe en el classpath de test. No hay fallback a PostgreSQL externo. */
public class IsolatedPostgresInitializer
        implements ApplicationContextInitializer<ConfigurableApplicationContext>, Ordered {

    private static final class Database {
        static final PostgreSQLContainer INSTANCE = start();

        private static PostgreSQLContainer start() {
            PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:17-alpine")
                    .withDatabaseName("webjudicial_test")
                    .withUsername("webjudicial_test")
                    .withPassword(UUID.randomUUID().toString())
                    .withReuse(false)
                    .withInitScript("test-db/DB_judicial.sql");
            // Si Docker o la inicializacion fallan, el contexto no puede arrancar.
            postgres.start();
            try (var connection = java.sql.DriverManager.getConnection(postgres.getJdbcUrl(), postgres.getUsername(), postgres.getPassword())) {
                org.springframework.jdbc.datasource.init.ScriptUtils.executeSqlScript(connection,
                        new org.springframework.core.io.ClassPathResource("test-db/migrations/003_solicitudes_presentacion.sql"));
                org.springframework.jdbc.datasource.init.ScriptUtils.executeSqlScript(connection,
                        new org.springframework.core.io.ClassPathResource("test-db/migrations/008_marcas_historicas_nullable.sql"));
                org.springframework.jdbc.datasource.init.ScriptUtils.executeSqlScript(connection,
                        new org.springframework.core.io.ClassPathResource("test-db/migrations/012_auditoria_exportaciones_reportes.sql"));
            } catch (java.sql.SQLException e) { throw new IllegalStateException("Migración aislada falló", e); }
            Runtime.getRuntime().addShutdownHook(new Thread(postgres::stop, "test-postgres-stop"));
            return postgres;
        }
    }

    @Override
    public int getOrder() { return Ordered.LOWEST_PRECEDENCE; }

    @Override
    public void initialize(ConfigurableApplicationContext context) {
        var postgres = Database.INSTANCE;
        var environment = context.getEnvironment();
        environment.setActiveProfiles("test");
        Map<String, Object> properties = new LinkedHashMap<>();
        properties.put("spring.datasource.url", postgres.getJdbcUrl());
        properties.put("spring.datasource.hikari.jdbc-url", postgres.getJdbcUrl());
        properties.put("spring.datasource.username", postgres.getUsername());
        properties.put("spring.datasource.password", postgres.getPassword());
        properties.put("spring.datasource.driver-class-name", "org.postgresql.Driver");
        // "false" desactiva la condicion de autoconfiguracion JNDI, incluso si llega por entorno.
        properties.put("spring.datasource.jndi-name", "false");
        properties.put("spring.jpa.hibernate.ddl-auto", "validate");
        properties.put("spring.flyway.enabled", "false");
        properties.put("spring.sql.init.mode", "never");
        properties.put("app.security.bootstrap.enabled", "false");
        properties.put("app.dev.seed.enabled", "false");
        properties.put("app.security.session.local-http", "false");
        properties.put("app.security.jwt.secret", Base64.getEncoder().encodeToString(new SecureRandom().generateSeed(32)));
        properties.put("app.security.jwt.ttl", "PT1H");
        environment.getPropertySources().addFirst(new MapPropertySource("isolated-test-postgres", properties));
        // Se ejecuta despues de personalizar el contexto, antes de instanciar DataSource/runners.
        context.addBeanFactoryPostProcessor(factory -> verify(environment, postgres));
    }

    static void verify(Environment environment, PostgreSQLContainer postgres) {
        if (!java.util.Arrays.equals(environment.getActiveProfiles(), new String[]{"test"})
                || !postgres.getJdbcUrl().equals(environment.getProperty("spring.datasource.url"))
                || !postgres.getJdbcUrl().equals(environment.getProperty("spring.datasource.hikari.jdbc-url"))
                || !postgres.getUsername().equals(environment.getProperty("spring.datasource.username"))
                || !postgres.getPassword().equals(environment.getProperty("spring.datasource.password"))
                || !"false".equals(environment.getProperty("spring.datasource.jndi-name"))
                || !"false".equals(environment.getProperty("app.security.bootstrap.enabled"))
                || !"false".equals(environment.getProperty("app.dev.seed.enabled"))
                || !"false".equals(environment.getProperty("app.security.session.local-http"))
                || !"false".equals(environment.getProperty("spring.flyway.enabled"))
                || !"never".equals(environment.getProperty("spring.sql.init.mode"))
                || !"validate".equals(environment.getProperty("spring.jpa.hibernate.ddl-auto"))) {
            throw new IllegalStateException("Pruebas bloqueadas: configuracion fuera del PostgreSQL temporal aislado");
        }
    }
}
