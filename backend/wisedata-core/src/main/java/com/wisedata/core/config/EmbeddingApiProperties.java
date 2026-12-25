package com.wisedata.core.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.context.annotation.Configuration;

@Data
@Configuration
@ConfigurationProperties(prefix = "wisedata.knowledge.embedding")
public class EmbeddingApiProperties {

    /**
     * 单次 embeddings 请求包含的文档数。
     * 通义等上游通常要求 batch ≤ 25（见 invalid_parameter_error input.contents）。
     */
    private int batchSize = 25;

    /** 硬上限，防止配置超过上游 batch 限制 */
    private int maxBatchSize = 25;

    /** 批次之间的间隔（毫秒），默认约 11s，配合约 60 次/分钟配额 */
    private long batchDelayMs = 11_000L;

    /** 遇到 429 限流时等待后重试（毫秒） */
    private long rateLimitBackoffMs = 65_000L;

    /** 单批嵌入失败时的最大重试次数 */
    private int maxRetriesPerBatch = 3;
}