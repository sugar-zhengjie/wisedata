package com.wisedata.analytics.graph;

import com.alibaba.cloud.ai.graph.CompileConfig;
import com.alibaba.cloud.ai.graph.checkpoint.BaseCheckpointSaver;
import com.alibaba.cloud.ai.graph.checkpoint.config.SaverConfig;
import com.alibaba.cloud.ai.graph.checkpoint.savers.MemorySaver;
import com.wisedata.core.config.AnalyticsProperties;
import com.wisedata.core.config.AskGraphCheckpointSaver;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Slf4j
@Configuration
@RequiredArgsConstructor
public class AskWorkflowGraphCheckpointConfiguration {

    private final AnalyticsProperties analyticsProperties;

    @Bean
    public MemorySaver askWorkflowGraphMemorySaver() {
        return new MemorySaver();
    }

    @Bean
    public CompileConfig askWorkflowGraphCompileConfig(
            MemorySaver askWorkflowGraphMemorySaver,
            ObjectProvider<AskWorkflowRedisCheckpointSaverHolder> redisHolder) {
        AskGraphCheckpointSaver saver = analyticsProperties.resolvedCheckpointSaver();
        if (!saver.clarifyingInterruptEnabled()) {
            return CompileConfig.builder().build();
        }
        CompileConfig.Builder builder = CompileConfig.builder().interruptBefore("map_terminal");
        if (saver.registersGraphSaver()) {
            BaseCheckpointSaver checkpointSaver = switch (saver) {
                case MEMORY -> askWorkflowGraphMemorySaver;
                case REDIS -> {
                    if (redisHolder.getIfAvailable() != null) {
                        log.info("Ask Graph checkpoint: RedisSaver (Redisson)");
                        yield redisHolder.getObject().saver();
                    }
                    log.warn(
                            "ask-graph-checkpoint-saver=redis but RedisSaver bean unavailable; "
                                    + "fallback={}. Check Redisson (spring.data.redis) and RedisSaver on classpath.",
                            analyticsProperties.getAskGraphCheckpointRedisFallback());
                    yield resolveRedisFallbackSaver(askWorkflowGraphMemorySaver);
                }
                default -> askWorkflowGraphMemorySaver;
            };
            builder.saverConfig(SaverConfig.builder().register(checkpointSaver).build());
        }
        return builder.build();
    }

    private BaseCheckpointSaver resolveRedisFallbackSaver(MemorySaver memorySaver) {
        return memorySaver;
    }
}