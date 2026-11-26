package com.ffdl.webjudicial.legacy;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;

import com.ffdl.webjudicial.legacy.config.LegacyPreparacionHttpConfig;
import com.ffdl.webjudicial.legacy.config.LegacyPreparacionConexionConfig;
import com.ffdl.webjudicial.legacy.config.LegacyPreparacionHttpConfig.DestinoVerificado;
import javax.sql.DataSource;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

class LegacyPreparacionApiConfigTests {
    private final DataSource fuente = mock(DataSource.class);
    private final ApplicationContextRunner contexto = new ApplicationContextRunner()
            .withUserConfiguration(LegacyPreparacionHttpConfig.class, LegacyPreparacionConexionConfig.class)
            .withBean(DataSource.class, () -> fuente)
            .withPropertyValues("legacy.preview.enabled=true", "legacy.preparacion.enabled=true",
                    "spring.datasource.url=jdbc:postgresql://127.0.0.1:41071/legacy3d1_abcdef012345");

    @Test
    void exigeIndicadorPropioYPerfilDeLaboratorio() {
        contexto.withPropertyValues("legacy.preparacion.api.enabled=true")
                .run(ctx -> assertThat(ctx).doesNotHaveBean(DestinoVerificado.class));
        laboratorio().withPropertyValues("legacy.preparacion.enabled=false", "legacy.preparacion.api.enabled=true")
                .run(ctx -> assertThat(ctx).doesNotHaveBean(DestinoVerificado.class)
                        .doesNotHaveBean(LegacyPreparacionConexionConfig.FUENTE));
        verifyNoInteractions(fuente);
    }

    @Test
    void marcadorAusenteOInvalidoFallaAntesDeConectar() {
        laboratorio().withPropertyValues("legacy.preparacion.api.enabled=true",
                "legacy.preparacion.api.lab-marker=invalido",
                "legacy.preparacion.jdbc-url=jdbc:postgresql://127.0.0.1:41071/legacy3d1_abcdef012345").run(ctx -> {
                    assertThat(ctx).hasFailed();
                    assertThat(ctx.getStartupFailure()).hasRootCauseMessage(
                            "Destino de preparación Legacy fuera del laboratorio autorizado");
                });
        verifyNoInteractions(fuente);
    }

    @Test
    void rechazaElDestinoHabitualAntesDeConectar() {
        laboratorio().withPropertyValues("legacy.preparacion.api.enabled=true",
                "legacy.preparacion.api.lab-marker=" + java.util.UUID.randomUUID(),
                "legacy.preparacion.jdbc-url=jdbc:postgresql://127.0.0.1:5433/webjudicial").run(ctx -> {
                    assertThat(ctx).hasFailed();
                    assertThat(ctx.getStartupFailure()).hasRootCauseMessage(
                            "Destino de preparación Legacy fuera del laboratorio autorizado");
                });
        verifyNoInteractions(fuente);
    }

    @Test
    void credencialAusenteYUrlConParametrosSeRechazanSinFallback() {
        var propiedades = laboratorio().withPropertyValues(
                "legacy.preparacion.api.lab-marker=" + java.util.UUID.randomUUID(),
                "legacy.preparacion.db-user=legacy_writer");
        propiedades.withPropertyValues(
                "legacy.preparacion.jdbc-url=jdbc:postgresql://127.0.0.1:41071/legacy3d1_abcdef012345",
                "legacy.preparacion.db-password=",
                "legacy.preparacion.lab-tls-disabled=true").run(ctx -> {
                    assertThat(ctx).hasFailed();
                    assertThat(ctx.getStartupFailure()).hasRootCauseMessage(
                            "Configuración de conexión de preparación Legacy inválida");
                });
        propiedades.withPropertyValues(
                "legacy.preparacion.jdbc-url=jdbc:postgresql://127.0.0.1:41071/legacy3d1_abcdef012345?password=valor-sintetico")
                .run(ctx -> {
                    assertThat(ctx).hasFailed();
                    assertThat(ctx.getStartupFailure()).hasRootCauseMessage(
                            "Destino de preparación Legacy fuera del laboratorio autorizado");
                    assertThat(org.assertj.core.util.Throwables.getStackTrace(ctx.getStartupFailure()))
                            .doesNotContain("valor-sintetico");
                });
        verifyNoInteractions(fuente);
    }

    @Test
    void rechazaUnaBaseDistintaAunqueSeaDeLaboratorio() {
        laboratorio().withPropertyValues("legacy.preparacion.api.lab-marker=" + java.util.UUID.randomUUID(),
                "legacy.preparacion.jdbc-url=jdbc:postgresql://127.0.0.1:41071/legacy3d1_abcdef012346")
                .run(ctx -> {
                    assertThat(ctx).hasFailed();
                    assertThat(ctx.getStartupFailure()).hasRootCauseMessage(
                            "Destino de preparación Legacy fuera del laboratorio autorizado");
                });
        verifyNoInteractions(fuente);
    }

    private ApplicationContextRunner laboratorio() {
        return contexto.withInitializer(ctx -> ctx.getEnvironment().setActiveProfiles("legacy-preparacion-lab"));
    }
}
