package com.ffdl.webjudicial.historico.config;

import com.ffdl.webjudicial.historico.service.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.*;

@Configuration(proxyBeanMethods=false)
@ConditionalOnProperty(name={"historical.migration.enabled","historical.migration.h2a.enabled"},havingValue="true")
public class HistoricalBatchConfig {
    @Bean HistoricalBatchPlanner historicalBatchPlanner(HistoricalWorkbookReader reader,HistoricalMigrationPlanner planner,
            @Value("${historical.migration.dry-run:true}") boolean dryRun,
            @Value("${historical.migration.h2a.writes-enabled:false}") boolean writes) {
        HistoricalBatchSafety.requireDryRun(dryRun,writes);
        return new HistoricalBatchPlanner(reader,planner);
    }
}
