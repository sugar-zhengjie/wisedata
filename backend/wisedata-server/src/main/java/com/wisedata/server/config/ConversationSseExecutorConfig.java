package com.wisedata.server.config;

import com.wisedata.core.config.HarnessProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;

import java.util.concurrent.Executor;
import java.util.concurrent.ThreadPoolExecutor;

@Configuration
public class ConversationSseExecutorConfig {

    @Bean(name = "conversationSseExecutor")
    public Executor conversationSseExecutor(HarnessProperties harnessProperties) {
        HarnessProperties.Concurrency conf = harnessProperties.getConcurrency();
        ThreadPoolTaskExecutor executor = new ThreadPoolTaskExecutor();
        int pool = Math.max(1, conf.getSsePoolSize());
        executor.setCorePoolSize(pool);
        executor.setMaxPoolSize(pool);
        executor.setQueueCapacity(Math.max(1, conf.getSseQueueCapacity()));
        executor.setThreadNamePrefix("conversation-sse-");
        executor.setRejectedExecutionHandler(new ThreadPoolExecutor.AbortPolicy());
        executor.initialize();
        return executor;
    }
}
