package com.wisedata.core.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

@Configuration
public class AskLlmExecutorConfig {

    @Bean(name = "askLlmExecutor", destroyMethod = "shutdown")
    public ExecutorService askLlmExecutor(AnalyticsProperties analyticsProperties) {
        int pool = Math.max(1, analyticsProperties.getAskLlmPoolSize());
        int queue = Math.max(1, analyticsProperties.getAskLlmQueueCapacity());
        ThreadPoolExecutor executor = new ThreadPoolExecutor(
                pool,
                pool,
                60L,
                TimeUnit.SECONDS,
                new LinkedBlockingQueue<>(queue),
                r -> {
                    Thread t = new Thread(r);
                    t.setName("ask-llm-" + t.threadId());
                    t.setDaemon(true);
                    return t;
                },
                new ThreadPoolExecutor.AbortPolicy());
        executor.allowCoreThreadTimeOut(true);
        return executor;
    }
}
