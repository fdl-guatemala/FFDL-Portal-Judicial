package com.ffdl.webjudicial.legacy.config;

import com.zaxxer.hikari.HikariConfig;
import com.zaxxer.hikari.HikariDataSource;
import java.util.UUID;
import java.util.regex.Pattern;
import javax.sql.DataSource;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;
import org.springframework.jdbc.support.JdbcTransactionManager;

@Configuration(proxyBeanMethods = false)
@Profile("legacy-preparacion-lab")
@ConditionalOnProperty(name = {"legacy.preparacion.enabled", "legacy.preview.enabled"}, havingValue = "true")
public class LegacyPreparacionConexionConfig {
    public static final String FUENTE = "legacyPreparacionDataSource";
    public static final String TRANSACCIONES = "legacyPreparacionTransactionManager";
    private static final Pattern JDBC_LAB = Pattern.compile(
            "jdbc:postgresql://127\\.0\\.0\\.1:([0-9]{4,5})/(legacy3d1_[a-f0-9]{12})");
    private static final String CONFIG_INVALIDA = "Configuración de conexión de preparación Legacy inválida";
    static final String DESTINO_INVALIDO = "Destino de preparación Legacy fuera del laboratorio autorizado";

    @Bean(name = FUENTE, defaultCandidate = false)
    @Qualifier(FUENTE)
    HikariDataSource conexion(
            @Value("${legacy.preparacion.jdbc-url:}") String url,
            @Value("${spring.datasource.url:}") String urlPrincipal,
            @Value("${legacy.preparacion.db-user:}") String usuario,
            @Value("${legacy.preparacion.db-password:}") String secreto,
            @Value("${legacy.preparacion.ssl-root-cert:}") String certificado,
            @Value("${legacy.preparacion.lab-tls-disabled:false}") boolean sinTls,
            @Value("${legacy.preparacion.pool.max-size:4}") int maximo,
            @Value("${legacy.preparacion.pool.connection-timeout-ms:4000}") long espera,
            @Value("${legacy.preparacion.api.lab-marker:}") String marcador) {
        var destino = JDBC_LAB.matcher(url);
        // Las claves foráneas de propietario y actor apuntan a usuarios de la base principal.
        if (!destino.matches() || !url.equals(urlPrincipal)) throw new IllegalStateException(DESTINO_INVALIDO);
        int puerto = Integer.parseInt(destino.group(1));
        if (puerto <= 1024 || puerto > 65535 || puerto == 5432 || puerto == 5433)
            throw new IllegalStateException(DESTINO_INVALIDO);
        UUID testigo;
        try {
            testigo = UUID.fromString(marcador);
        } catch (IllegalArgumentException error) {
            throw new IllegalStateException(DESTINO_INVALIDO);
        }
        if (!"legacy_writer".equals(usuario) || secreto.isBlank() || maximo < 1 || maximo > 16
                || espera < 250 || espera > 30_000 || (!sinTls && certificado.isBlank())
                || (sinTls && !certificado.isBlank()))
            throw new IllegalStateException(CONFIG_INVALIDA);

        var config = new HikariConfig();
        config.setPoolName("legacy-preparacion");
        config.setJdbcUrl(url);
        config.setUsername(usuario);
        config.setPassword(secreto);
        config.setMinimumIdle(0);
        config.setMaximumPoolSize(maximo);
        config.setConnectionTimeout(espera);
        // La verificación siguiente controla el fallo de arranque y su diagnóstico.
        config.setInitializationFailTimeout(-1);
        config.addDataSourceProperty("sslmode", sinTls ? "disable" : "verify-full");
        if (!sinTls) config.addDataSourceProperty("sslrootcert", certificado);
        config.addDataSourceProperty("connectTimeout", "4");
        config.addDataSourceProperty("socketTimeout", "15");
        var fuente = new HikariDataSource(config);
        try {
            LegacyPreparacionHttpConfig.verificar(fuente, destino.group(2), puerto, testigo);
            return fuente;
        } catch (RuntimeException fallo) {
            fuente.close();
            throw new IllegalStateException(DESTINO_INVALIDO);
        }
    }

    @Bean(name = TRANSACCIONES, defaultCandidate = false)
    @Qualifier(TRANSACCIONES)
    JdbcTransactionManager gestor(@Qualifier(FUENTE) DataSource fuente) {
        var gestor = new JdbcTransactionManager(fuente);
        gestor.setValidateExistingTransaction(true);
        gestor.setEnforceReadOnly(true);
        return gestor;
    }
}
