package com.ffdl.webjudicial.legacy;

import static org.assertj.core.api.Assertions.assertThat;

import com.ffdl.webjudicial.legacy.config.LegacyEvaluacionDisposicionConfig;
import com.ffdl.webjudicial.legacy.service.LegacyEvaluacionDisposicion;
import javax.sql.DataSource;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

class LegacyEvaluacionDisposicionConfigTests {
    private final ApplicationContextRunner contexto = new ApplicationContextRunner()
            .withUserConfiguration(LegacyEvaluacionDisposicionConfig.class);

    @Test
    void desactivadaPorDefectoSinPedirCredenciales() {
        contexto.run(ctx -> assertThat(ctx).doesNotHaveBean(LegacyEvaluacionDisposicion.class)
                .doesNotHaveBean(DataSource.class));
    }

    @Test
    void exigeConexionIndependienteYSuConfiguracionSeMantienePrivada() {
        var activo = contexto.withPropertyValues("legacy.disposicion.evaluacion.enabled=true",
                "spring.datasource.url=jdbc:postgresql://principal.invalid:5432/portal");
        activo.run(ctx -> assertThat(ctx).hasFailed());
        activo.withPropertyValues("legacy.disposicion.evaluacion.jdbc-url=jdbc:postgresql://tecnico.invalid:5432/portal",
                        "legacy.disposicion.evaluacion.password=secreto_sintetico")
                .run(ctx -> assertThat(ctx).hasSingleBean(LegacyEvaluacionDisposicion.class)
                        .doesNotHaveBean(DataSource.class));
    }

    @Test
    void rechazaOpcionesQuePuedanCambiarIdentidadOTlsSinExponerLaUrl() {
        contexto.withPropertyValues("legacy.disposicion.evaluacion.enabled=true",
                "legacy.disposicion.evaluacion.jdbc-url=jdbc:postgresql://tecnico.invalid:5432/portal?user=otro&sslmode=disable",
                "legacy.disposicion.evaluacion.password=secreto_sintetico")
                .run(ctx -> {
                    assertThat(ctx).hasFailed();
                    assertThat(ctx.getStartupFailure()).hasRootCauseMessage("Destino JDBC de evaluación Legacy inválido");
                    assertThat(ctx.getStartupFailure()).hasStackTraceContaining("Destino JDBC de evaluación Legacy inválido")
                            .hasMessageNotContaining("secreto_sintetico").hasMessageNotContaining("user=otro");
                });
    }
}
