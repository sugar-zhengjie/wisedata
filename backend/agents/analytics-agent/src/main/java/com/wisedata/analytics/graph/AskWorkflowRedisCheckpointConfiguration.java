package com.wisedata.analytics.graph;

import com.alibaba.cloud.ai.graph.checkpoint.BaseCheckpointSaver;
import com.wisedata.core.config.AnalyticsProperties;
import com.wisedata.core.config.AskGraphCheckpointSaver;
import org.redisson.api.RedissonClient;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
@ConditionalOnProperty(name = "wisedata.analytics.ask-graph-checkpoint-saver", havingValue = "redis")
@ConditionalOnClass(name = "com.alibaba.cloud.ai.graph.checkpoint.savers.redis.RedisSaver")
public class AskWorkflowRedisCheckpointConfiguration {

    @Bean
    public AskWorkflowRedisCheckpointSaverHolder askWorkflowRedisCheckpointSaverHolder(
            RedissonClient redissonClient,
            AnalyticsProperties analyticsProperties) {
        if (analyticsProperties.resolvedCheckpointSaver() != AskGraphCheckpointSaver.REDIS) {
            throw new IllegalStateException("ask-graph-checkpoint-saver must be redis when Redis saver bean is active");
        }
        try {
            Class<?> redisSaverClass = Class.forName(
                    "com.alibaba.cloud.ai.graph.checkpoint.savers.redis.RedisSaver");
            Object builder = redisSaverClass.getMethod("builder").invoke(null);
            builder.getClass().getMethod("redisson", RedissonClient.class).invoke(builder, redissonClient);
            BaseCheckpointSaver saver = (BaseCheckpointSaver) builder.getClass().getMethod("build").invoke(builder);
            return new AskWorkflowRedisCheckpointSaverHolder(saver);
        } catch (ReflectiveOperationException ex) {
            throw new IllegalStateException("Failed to create RedisSaver", ex);
        }
    }
}