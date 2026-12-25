package com.wisedata.core.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.context.annotation.Configuration;

@Data
@Configuration
@ConfigurationProperties(prefix = "wisedata.rag.hybrid")
public class RagProperties {
    private boolean enabled = true;
    private int vectorTopK = 40;
    private int bm25TopK = 40;
    private int fuseTopK = 30;
    private int rerankTopK = 8;
    private int rrfK = 60;
    /** 使用 LLM 作为 Rerank（需配置 RERANK 或 CHAT 默认模型） */
    private boolean llmRerankEnabled = true;
    /** 单次检索最多用 LLM 评分的文档条数（每条一次 Chat 调用） */
    private int llmRerankMaxCandidates = 8;
}