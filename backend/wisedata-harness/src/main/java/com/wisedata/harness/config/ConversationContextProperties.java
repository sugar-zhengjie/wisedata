package com.wisedata.harness.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.context.annotation.Configuration;

/**
 * 多轮对话上下文：近期原文窗口 + 滚动摘要 + RAG query 扩展。
 */
@Data
@Configuration
@ConfigurationProperties(prefix = "wisedata.harness.conversation")
public class ConversationContextProperties {

    private boolean enabled = true;
    /** 进入 LLM 的近期消息条数（user+assistant 合计） */
    private int recentMessageLimit = 10;
    /** 超过该条数后尝试压缩更早历史为 session 摘要（仍全量保留 conversation_message） */
    private int summarizeAfterMessages = 24;
    private boolean rollingSummaryEnabled = true;
    private int summaryMaxChars = 2000;
    private boolean ragQueryExpansionEnabled = true;
    private int ragQueryMaxChars = 1024;
}