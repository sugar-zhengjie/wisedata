package com.wisedata.analytics.graph;

import com.alibaba.cloud.ai.graph.CompileConfig;
import com.alibaba.cloud.ai.graph.checkpoint.config.SaverConfig;
import com.alibaba.cloud.ai.graph.checkpoint.savers.MemorySaver;
import com.wisedata.core.config.AnalyticsProperties;
import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
@RequiredArgsConstructor
public class AskWorkflowGraphCheckpointConfiguration {

    private final AnalyticsProperties analyticsProperties;

    @Bean
    public MemorySaver askWorkflowGraphMemorySaver() {
        return new MemorySaver();
    }

    @Bean
    public CompileConfig askWorkflowGraphCompileConfig(MemorySaver askWorkflowGraphMemorySaver) {
        if (!analyticsProperties.isAskWorkflowGraphCheckpoint()) {
            return CompileConfig.builder().build();
        }
        return CompileConfig.builder()
                .saverConfig(SaverConfig.builder().register(askWorkflowGraphMemorySaver).build())
                .interruptBefore("map_terminal")
                .build();
    }
}