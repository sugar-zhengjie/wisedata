package com.wisedata.analytics.graph;

import org.redisson.Redisson;
import org.redisson.api.RedissonClient;
import org.redisson.config.Config;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.util.StringUtils;

/**
 * 手动创建 Redisson，避免 redisson-spring-boot-starter 依赖已移除的 Boot3 {@code RedisProperties}。
 */
@Configuration
@ConditionalOnProperty(name = "wisedata.analytics.ask-graph-checkpoint-saver", havingValue = "redis")
public class WiseDataRedissonClientConfiguration {

    @Bean(destroyMethod = "shutdown")
    public RedissonClient redissonClient(
            @Value("${spring.data.redis.host:localhost}") String host,
            @Value("${spring.data.redis.port:6379}") int port,
            @Value("${spring.data.redis.password:}") String password,
            @Value("${spring.data.redis.database:0}") int database) {
        Config config = new Config();
        String address = "redis://" + host + ":" + port;
        var server = config.useSingleServer()
                .setAddress(address)
                .setDatabase(database);
        if (StringUtils.hasText(password)) {
            server.setPassword(password);
        }
        return Redisson.create(config);
    }
}