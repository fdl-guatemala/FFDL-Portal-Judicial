package com.ffdl.webjudicial.legacy.config;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Profile;

@Target(ElementType.TYPE)
@Retention(RetentionPolicy.RUNTIME)
@Profile("legacy-preparacion-lab")
@ConditionalOnProperty(name = {"legacy.preview.enabled", "legacy.preparacion.enabled",
        "legacy.preparacion.api.enabled"}, havingValue = "true")
public @interface LegacyPreparacionApiLaboratorio {}
