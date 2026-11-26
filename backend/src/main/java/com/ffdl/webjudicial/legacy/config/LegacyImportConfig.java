package com.ffdl.webjudicial.legacy.config;

import com.ffdl.webjudicial.legacy.service.*;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;

@Configuration(proxyBeanMethods = false)
@ConditionalOnProperty(name = "legacy.import.enabled", havingValue = "true")
@EnableConfigurationProperties(LegacyImportProperties.class)
@EnableScheduling
public class LegacyImportConfig {
    @Bean LegacyExcelReader legacyExcelReader(
            @org.springframework.beans.factory.annotation.Value("${legacy.import.check-financial-totals:false}") boolean checkTotals) {
        return new LegacyExcelReader(new LegacyValidator(checkTotals));
    }
    @Bean LegacyDirectoryScanner legacyDirectoryScanner(LegacyImportProperties properties, LegacyExcelReader reader) {
        return new LegacyDirectoryScanner(properties, reader);
    }
}
