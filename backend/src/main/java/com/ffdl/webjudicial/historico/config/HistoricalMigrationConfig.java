package com.ffdl.webjudicial.historico.config;

import com.ffdl.webjudicial.historico.service.HistoricalWorkbookReader;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration(proxyBeanMethods = false)
@ConditionalOnProperty(name = "historical.migration.enabled", havingValue = "true")
public class HistoricalMigrationConfig {
    @Bean com.ffdl.webjudicial.historico.service.HistoricalMigrationPlanner historicalMigrationPlanner(
            HistoricalWorkbookReader reader,com.ffdl.webjudicial.historico.service.HistoricalReconciliation reconciliation) {
        return new com.ffdl.webjudicial.historico.service.HistoricalMigrationPlanner(reader,reconciliation);
    }
    @Bean com.ffdl.webjudicial.historico.service.HistoricalReconciliation historicalReconciliation(HistoricalWorkbookReader reader) {
        return new com.ffdl.webjudicial.historico.service.HistoricalReconciliation(reader);
    }
    @Bean HistoricalWorkbookReader historicalWorkbookReader(
            @Value("${historical.migration.dry-run:true}") boolean dryRun) {
        if (!dryRun) throw new IllegalStateException("H1 permite exclusivamente DRY-RUN");
        return new HistoricalWorkbookReader();
    }
}
