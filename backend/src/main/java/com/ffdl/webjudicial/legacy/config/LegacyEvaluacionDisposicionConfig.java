package com.ffdl.webjudicial.legacy.config;

import com.ffdl.webjudicial.legacy.service.LegacyEvaluacionDisposicion;
import io.micrometer.core.instrument.MeterRegistry;
import java.net.URI;
import java.util.Properties;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.Environment;
import org.springframework.jdbc.datasource.DriverManagerDataSource;

@Configuration(proxyBeanMethods = false)
@ConditionalOnProperty(name = "legacy.disposicion.evaluacion.enabled", havingValue = "true")
public class LegacyEvaluacionDisposicionConfig {
    @Bean
    LegacyEvaluacionDisposicion legacyEvaluacionDisposicion(Environment env, ObjectProvider<MeterRegistry> metricas) {
        String url = env.getRequiredProperty("legacy.disposicion.evaluacion.jdbc-url");
        String secreto = env.getRequiredProperty("legacy.disposicion.evaluacion.password");
        validarUrl(url);
        if (secreto.isBlank()) throw new IllegalArgumentException("Falta la credencial técnica de evaluación Legacy");

        var propiedades = new Properties();
        propiedades.setProperty("sslmode", "verify-full");
        propiedades.setProperty("connectTimeout", "5");
        propiedades.setProperty("socketTimeout", "10");

        // La conexión dedicada no se registra como DataSource de la aplicación.
        var fuente = new DriverManagerDataSource(url, LegacyEvaluacionDisposicion.ROL_TECNICO, secreto);
        fuente.setConnectionProperties(propiedades);
        return new LegacyEvaluacionDisposicion(fuente, metricas.getIfUnique());
    }

    private static void validarUrl(String url) {
        try {
            if (url.startsWith("jdbc:postgresql://")) {
                var destino = URI.create(url.substring("jdbc:".length()));
                if (destino.getHost() != null && destino.getPort() > 0 && destino.getPort() <= 65535
                        && destino.getRawPath().matches("/[a-zA-Z0-9_]+")
                        && destino.getRawUserInfo() == null && destino.getRawQuery() == null
                        && destino.getRawFragment() == null)
                    return;
            }
        } catch (IllegalArgumentException error) {
            // El valor suministrado puede contener secretos y se excluye del diagnóstico.
        }
        throw new IllegalArgumentException("Destino JDBC de evaluación Legacy inválido");
    }
}
