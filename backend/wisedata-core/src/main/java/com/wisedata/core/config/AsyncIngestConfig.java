package com.wisedata.core.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableAsync;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;

import java.util.concurrent.Executor;

@Configuration
@EnableAsync
public class AsyncIngestConfig {

    @Bean(name = "volumeIngestExecutor")
    public Executor volumeIngestExecutor(HarnessProperties properties) {
        ThreadPoolTaskExecutor executor = new ThreadPoolTaskExecutor();
        executor.setCorePoolSize(properties.getIngestPoolSize());
        executor.setMaxPoolSize(properties.getIngestPoolSize());
        executor.setQueueCapacity(100);
        executor.setThreadNamePrefix("volume-ingest-");
        executor.initialize();
        return executor;
    }

    @Bean(name = "datasetSyncExecutor")
    public Executor datasetSyncExecutor() {
        ThreadPoolTaskExecutor executor = new ThreadPoolTaskExecutor();
        executor.setCorePoolSize(2);
        executor.setMaxPoolSize(4);
        executor.setQueueCapacity(100);
        executor.setThreadNamePrefix("dataset-sync-");
        executor.initialize();
        return executor;
    }

    @Bean(name = "knowledgeDocExecutor")
    public Executor knowledgeDocExecutor() {
        ThreadPoolTaskExecutor executor = new ThreadPoolTaskExecutor();
        executor.setCorePoolSize(2);
        executor.setMaxPoolSize(4);
        executor.setQueueCapacity(50);
        executor.setThreadNamePrefix("knowledge-doc-");
        executor.initialize();
        return executor;
    }

    @Bean(name = "etlRerunExecutor")
    public Executor etlRerunExecutor() {
        ThreadPoolTaskExecutor executor = new ThreadPoolTaskExecutor();
        executor.setCorePoolSize(2);
        executor.setMaxPoolSize(4);
        executor.setQueueCapacity(50);
        executor.setThreadNamePrefix("etl-rerun-");
        executor.initialize();
        return executor;
    }
}