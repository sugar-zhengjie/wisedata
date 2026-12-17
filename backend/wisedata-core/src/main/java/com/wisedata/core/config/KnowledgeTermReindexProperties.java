package com.wisedata.core.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.context.annotation.Configuration;

@Data
@Configuration
@ConfigurationProperties(prefix = "wisedata.knowledge.term-reindex")
public class KnowledgeTermReindexProperties {

    /** 每批向量化条数（嵌入 API 按条计费/限流） */
    private int batchSize = 10;

    /** 每批之间的间隔（毫秒），默认约 11s，配合 60 次/分钟配额 */
    private long batchDelayMs = 11_000L;

    /** 遇到 429 限流时等待后重试（毫秒） */
    private long rateLimitBackoffMs = 65_000L;

    /** 单条术语向量化失败时的最大重试次数 */
    private int maxRetriesPerTerm = 3;
}