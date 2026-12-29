package com.wisedata.server.config;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Spring Boot 4 默认只注册 Jackson 3 {@code tools.jackson.databind.json.JsonMapper}，
 * 本仓库大量服务仍注入 Jackson 2 {@link ObjectMapper}（HTTP 手写 JSON、jjwt 传递依赖等）。
 */
@Configuration
@ConditionalOnClass(ObjectMapper.class)
public class Jackson2ObjectMapperConfiguration {

    @Bean
    @ConditionalOnMissingBean(ObjectMapper.class)
    ObjectMapper jackson2ObjectMapper() {
        return new ObjectMapper()
                .findAndRegisterModules()
                .disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS);
    }
}