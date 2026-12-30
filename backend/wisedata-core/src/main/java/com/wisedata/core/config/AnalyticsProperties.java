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
    /** v2 关闭时是否启用 Legacy 规则探索链（含 ad_hoc 与 llm 兜底）；默认关，问数主路径仅 LLM Plan */
    private boolean legacyExplorePlanners = false;
    /** 证据包：Schema 向量检索 TopK */
    private int askEvidenceTopK = 12;
    /** 证据包：catalog 最多表数（默认同 exploreLlmMaxTables） */
    private int askEvidenceMaxTables = 24;
    /** Plan/JOIN 提示中仅包含召回 Top-N 表（DataAgent 裁剪 catalog） */
    private int askCatalogTopN = 6;
    /** top1 与 top2 召回分差低于该比例时视为表歧义（仅澄清提示，不阻断规划） */
    private double askTableAmbiguityMinRelativeGap = 0.18;
    /** 单表 Plan 失败后是否走多表 JOIN 规划步骤 */
    private boolean askJoinPlanEnabled = true;
    private int askEvidenceMaxColumnsPerTable = 40;
    /** 证据检索前是否用 LLM 重写检索问句（DataAgent EvidenceRecall） */
    private boolean askEvidenceRewrite = false;
    /** 意图识别 LLM 超时（秒） */
    private int askIntentTimeoutSeconds = 15;
    /** Plan LLM 超时（秒） */
    private int askPlanTimeoutSeconds = 25;
    /** 问数 LLM 专用线程池大小，避免占满 ForkJoinPool.commonPool */
    private int askLlmPoolSize = 8;
    /** 问数 LLM 等待队列长度，满则快速失败 */
    private int askLlmQueueCapacity = 32;
    /** 是否启用 LLM 意图节点（关闭则用启发式 ANALYTICS_QUERY） */
    private boolean askIntentLlm = true;
    /** 是否启用 LLM Plan 节点（关闭则仅 clarify，用于 A–B 灰度） */
    private boolean askPlanLlm = true;
    /** Plan 之后优先绑定已发布 metricCode（对标 DataBuddy 指标优先） */
    private boolean askMetricFirstEnabled = true;

    /** 问数主路径使用 Alibaba StateGraph（plan + execute）；默认关便于回滚 */
    private boolean askWorkflowGraphEnabled = true;
    /** Graph 与 legacy {@code ask()} 双跑对比日志，仅 Graph 结果返回给用户 */
    private boolean askWorkflowGraphShadow = false;
    /** 会话 SSE 推送 graph_node 进度（需 askWorkflowGraphEnabled） */
    private boolean askWorkflowGraphStream = true;
    /**
     * Graph 澄清续答：off | slot_only | memory | redis。
     * 优先于 {@link #askWorkflowGraphCheckpoint}。
     */
    private String askGraphCheckpointSaver = "memory";
    /** @deprecated 使用 ask-graph-checkpoint-saver；true→memory，false→off */
    private boolean askWorkflowGraphCheckpoint = true;
    /** saver=redis 且 Redis 不可用时：memory | off */
    private String askGraphCheckpointRedisFallback = "memory";
    /** Execute 失败后可回 plan 重试次数（不含首次） */
    private int askExecuteRetryMax = 2;
    /** Plan 重试前写入结构化反思要点（规则；可选 LLM 增强） */
    private boolean askPlanReflectionEnabled = true;
    /** 校验/执行反思是否调用短 LLM（额外配额） */
    private boolean askPlanReflectionLlm = false;
    /** 结果质检 result_suspicious 是否转为软澄清 */
    private boolean askResultSuspiciousClarify = false;
    /** 探索 bounded ReAct（与主 StateGraph 互斥入口） */
    private boolean askExploreReactEnabled = false;
    private int askExploreReactMaxSteps = 6;

    public AskGraphCheckpointSaver resolvedCheckpointSaver() {
        if (askGraphCheckpointSaver != null && !askGraphCheckpointSaver.isBlank()) {
            return AskGraphCheckpointSaver.fromYaml(askGraphCheckpointSaver);
        }
        return askWorkflowGraphCheckpoint ? AskGraphCheckpointSaver.MEMORY : AskGraphCheckpointSaver.OFF;
    }

    public boolean isAskGraphClarifyCheckpointEnabled() {
        return resolvedCheckpointSaver().clarifyingInterruptEnabled();
    }

    public int getAskEvidenceMaxTables() {
        return askEvidenceMaxTables > 0 ? askEvidenceMaxTables : exploreLlmMaxTables;
    }

    public int getAskCatalogTopN() {
        if (askCatalogTopN > 0) {
            return askCatalogTopN;
        }
        return Math.min(6, getAskEvidenceMaxTables());
    }

    public int getAskEvidenceMaxColumnsPerTable() {
        return askEvidenceMaxColumnsPerTable > 0 ? askEvidenceMaxColumnsPerTable : exploreLlmMaxColumnsPerTable;
    }
}