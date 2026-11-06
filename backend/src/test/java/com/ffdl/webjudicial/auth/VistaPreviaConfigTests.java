package com.ffdl.webjudicial.auth;

import com.ffdl.webjudicial.auth.config.VistaPreviaConfig;
import org.junit.jupiter.api.Test;
import org.springframework.mock.env.MockEnvironment;
import static org.assertj.core.api.Assertions.*;

class VistaPreviaConfigTests {
    MockEnvironment local() {
        var env = new MockEnvironment().withProperty("app.dev.permission-preview.enabled", "true")
                .withProperty("server.address", "127.0.0.1").withProperty("spring.flyway.enabled", "false")
                .withProperty("spring.jpa.hibernate.ddl-auto", "validate");
        env.setActiveProfiles("dev"); return env;
    }
    @Test void apagadaPorDefecto() { assertThat(new VistaPreviaConfig(new MockEnvironment()).enabled()).isFalse(); }
    @Test void soloDevLocalSinInicializadores() {
        assertThat(new VistaPreviaConfig(local()).enabled()).isTrue();
        for (String[] profiles : new String[][]{{}, {"prod"}, {"dev", "prod"}, {"test"}}) {
            var env = local(); env.setActiveProfiles(profiles);
            assertThatIllegalStateException().isThrownBy(() -> new VistaPreviaConfig(env));
        }
        for (String[] property : new String[][]{{"server.address", "0.0.0.0"}, {"server.address", ""},
                {"app.dev.seed.enabled", "true"}, {"app.security.bootstrap.enabled", "true"},
                {"spring.flyway.enabled", "true"}, {"spring.jpa.hibernate.ddl-auto", "update"}, {"spring.sql.init.mode", "always"}}) {
            var env = local().withProperty(property[0], property[1]);
            assertThatIllegalStateException().isThrownBy(() -> new VistaPreviaConfig(env));
        }
    }
}
