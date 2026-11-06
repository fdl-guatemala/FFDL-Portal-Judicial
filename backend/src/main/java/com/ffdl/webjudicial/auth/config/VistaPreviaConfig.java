package com.ffdl.webjudicial.auth.config;

import java.util.Arrays;
import java.util.Set;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Component;

@Component
public class VistaPreviaConfig {
    private final boolean enabled;
    public VistaPreviaConfig(Environment env) {
        enabled = env.getProperty("app.dev.permission-preview.enabled", Boolean.class, false);
        if (!enabled) return;
        if (!Arrays.equals(env.getActiveProfiles(), new String[]{"dev"})
                || !Set.of("127.0.0.1", "::1").contains(env.getProperty("server.address", ""))
                || env.getProperty("app.dev.seed.enabled", Boolean.class, false)
                || env.getProperty("app.security.bootstrap.enabled", Boolean.class, false)
                || env.getProperty("spring.flyway.enabled", Boolean.class, true)
                || !"validate".equals(env.getProperty("spring.jpa.hibernate.ddl-auto", "").trim())
                || !"never".equals(env.getProperty("spring.sql.init.mode", "never"))) {
            throw new IllegalStateException("Vista previa requiere solo dev, servidor loopback, sin seed/bootstrap/inicializacion SQL y ddl-auto=validate");
        }
    }
    public boolean enabled() { return enabled; }
}
