package com.wisedata.core.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.task.TaskDecorator;
import org.springframework.scheduling.annotation.AsyncConfigurer;
import org.springframework.scheduling.annotation.EnableAsync;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;

import java.util.concurrent.Executor;

@Configuration
@EnableAsync(proxyTargetClass = true)
public class AsyncIngestConfig implements AsyncConfigurer {

    private final TaskDecorator taskDecorator;
    private final HarnessProperties harnessProperties;

    public AsyncIngestConfig(TaskDecorator wiseDataAsyncTaskDecorator, HarnessProperties harnessProperties) {
        this.taskDecorator = wiseDataAsyncTaskDecorator;
        this.harnessProperties = harnessProperties;
    }

    /** 未指定 executor 的 {@code @Async} 默认池（含 MDC + 项目上下文传播）。 */
    @Override
    public Executor getAsyncExecutor() {
        return buildExecutor("async-default-", 4, 8, 200);
    }

    @Bean(name = "volumeIngestExecutor")
    public Executor volumeIngestExecutor() {
        int pool = harnessProperties.getIngestPoolSize();
        return buildExecutor("volume-ingest-", pool, pool, 100);
    }

    @Bean(name = "datasetSyncExecutor")
    public Executor datasetSyncExecutor() {
        return buildExecutor("dataset-sync-", 2, 4, 100);
    }

    @Bean(name = "knowledgeDocExecutor")
    public Executor knowledgeDocExecutor() {
        return buildExecutor("knowledge-doc-", 2, 4, 50);
    }

    @Bean(name = "etlRerunExecutor")
    public Executor etlRerunExecutor() {
        return buildExecutor("etl-rerun-", 2, 4, 50);
    }

    @Bean(name = "plannerResumeExecutor")
    public Executor plannerResumeExecutor() {
        return buildExecutor("planner-resume-", 2, 4, 50);
    }

    private ThreadPoolTaskExecutor buildExecutor(String threadPrefix, int core, int max, int queue) {
        ThreadPoolTaskExecutor executor = new ThreadPoolTaskExecutor();
        executor.setCorePoolSize(core);
        executor.setMaxPoolSize(max);
        executor.setQueueCapacity(queue);
        executor.setThreadNamePrefix(threadPrefix);
        executor.setTaskDecorator(taskDecorator);
        executor.initialize();
        return executor;
    }
}