package com.wisedata.core.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

@Data
@Component
@ConfigurationProperties(prefix = "wisedata.analytics")
public class AnalyticsProperties {

    /** 定时刷新无保存身份时使用的项目角色（仅行级策略） */
    private String scheduleDefaultRole = "VIEWER";
    private int queryTimeoutSeconds = 60;
    private double qualityNullRateThreshold = 0.3;
    private int qualityMinDistinct = 2;
    private int qualityMinSampleRows = 10;
    private int retrievalTopK = 8;
    /** 为 true 时 DQ 最近一次 FAIL 将阻断问数 */
    private boolean dqBlockOnFailedCheck = false;
    private int dqWarnOnStaleHours = 72;
    /** 无已发布指标时，尝试按数仓列直接聚合（探索问数） */
    private boolean exploreWithoutPublishedMetric = true;
    /** 探索问数：按问题中的 table.column 做多表 JOIN（受试者键） */
    private boolean exploreMultiTableJoin = true;
    /** 问数推断口径后自动登记/复用语义维度与指标草稿 */
    private boolean autoMaintainSemanticFromAsk = true;
    /** 规则探索全部失败时，用 LLM + 数仓 catalog 生成探索 SQL（会消耗 Chat 配额） */
    private boolean exploreLlmPlanner = true;
    private int exploreLlmMaxTables = 24;
    private int exploreLlmMaxColumnsPerTable = 40;
    /** LLM 探索编译超时（秒），避免对话 API 长时间挂起 */
    private int exploreLlmTimeoutSeconds = 20;

    /** 通用问数管线 v2：RAG 证据包 → LLM 意图/规划 → DSL 校验（关闭则走 Legacy 探索链 + SlotFiller） */
    private boolean askPipelineV2 = true;
    /** v2 关闭时是否启用 Legacy 规则探索链（含 ad_hoc 与 llm 兜底） */
    private boolean legacyExplorePlanners = true;
    /** 证据包：Schema 向量检索 TopK */
    private int askEvidenceTopK = 12;
    /** 证据包：catalog 最多表数（默认同 exploreLlmMaxTables） */
    private int askEvidenceMaxTables = 24;
    private int askEvidenceMaxColumnsPerTable = 40;
    /** 证据检索前是否用 LLM 重写检索问句（DataAgent EvidenceRecall） */
    private boolean askEvidenceRewrite = false;
    /** 意图识别 LLM 超时（秒） */
    private int askIntentTimeoutSeconds = 15;
    /** Plan LLM 超时（秒） */
    private int askPlanTimeoutSeconds = 25;
    /** 是否启用 LLM 意图节点（关闭则用启发式 ANALYTICS_QUERY） */
    private boolean askIntentLlm = true;
    /** 是否启用 LLM Plan 节点（关闭则仅 clarify，用于 A–B 灰度） */
    private boolean askPlanLlm = true;

    public int getAskEvidenceMaxTables() {
        return askEvidenceMaxTables > 0 ? askEvidenceMaxTables : exploreLlmMaxTables;
    }

    public int getAskEvidenceMaxColumnsPerTable() {
        return askEvidenceMaxColumnsPerTable > 0 ? askEvidenceMaxColumnsPerTable : exploreLlmMaxColumnsPerTable;
    }
}