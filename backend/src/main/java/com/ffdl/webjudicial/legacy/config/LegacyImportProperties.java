package com.ffdl.webjudicial.legacy.config;

import java.nio.file.Path;
import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

@ConfigurationProperties("legacy.import")
public record LegacyImportProperties(@DefaultValue("false") boolean enabled,
        @DefaultValue("true") boolean dryRun, String directory,
        @DefaultValue("60s") Duration pollInterval, @DefaultValue("120s") Duration stabilityWindow) {
    public LegacyImportProperties {
        if (enabled && (!dryRun || directory == null || directory.isBlank()))
            throw new IllegalArgumentException("Legacy requiere dry-run=true y un directorio explícito");
        if (pollInterval.isNegative() || pollInterval.isZero() || stabilityWindow.isNegative()
                || stabilityWindow.isZero()) throw new IllegalArgumentException("Intervalos legacy deben ser positivos");
    }
    public Path directoryPath() { return Path.of(directory).toAbsolutePath().normalize(); }
}
