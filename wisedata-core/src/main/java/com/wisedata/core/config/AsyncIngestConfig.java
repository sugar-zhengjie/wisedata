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
}