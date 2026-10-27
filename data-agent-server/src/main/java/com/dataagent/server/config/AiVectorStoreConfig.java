package com.dataagent.server.config;

import org.springframework.ai.transformer.splitter.TokenTextSplitter;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class AiVectorStoreConfig {

    /**
     * 注册文本分块器 Bean，用于向量索引前的文档切分。
     *
     * @return TokenTextSplitter 实例
     */
    @Bean
    public TokenTextSplitter tokenTextSplitter() {
        return new TokenTextSplitter();
    }
}
