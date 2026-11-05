package com.ffdl.webjudicial.auth.config;

import java.time.Clock;
import org.springframework.context.annotation.*;

@Configuration
public class SesionConfig {
    @Bean Clock sessionClock() { return Clock.systemUTC(); }
    @Bean org.springframework.security.core.session.SessionRegistry sessionRegistry() {
        return new org.springframework.security.core.session.SessionRegistryImpl();
    }
    @Bean org.springframework.security.web.session.HttpSessionEventPublisher sessionEventPublisher() {
        return new org.springframework.security.web.session.HttpSessionEventPublisher();
    }
    @Bean org.springframework.security.web.context.HttpSessionSecurityContextRepository securityContextRepository() {
        return new org.springframework.security.web.context.HttpSessionSecurityContextRepository();
    }
}
