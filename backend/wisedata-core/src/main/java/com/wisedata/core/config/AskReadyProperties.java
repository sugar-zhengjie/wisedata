package com.wisedata.core.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.context.annotation.Configuration;

@Data
@Configuration
@ConfigurationProperties(prefix = "wisedata.ask")
public class AskReadyProperties {
    /** 低于该置信度时不自动生成 ETL 草案（仍返回 plan） */
    private double minConfidenceForExec = 0.55;
    /** 混合 RAG 无命中时是否强制澄清 */
    private boolean requireRagEvidenceForBuild = true;
    /** ANALYTICS 路由前是否运行分层就绪规划器 */
    private boolean plannerEnabledForAnalytics = true;
    /** ETL FULL 成功后是否在同一会话自动续跑原问数 */
    private boolean autoResumeAfterEtl = true;
    /** 已识别维度/指标且条件满足时，用户提问后直接执行问数（无需再点确认） */
    private boolean autoExecuteWhenReady = true;
    /**
     * 探索问数先出结果后，仍自动生成 ODS→DWD/DWS/ADS 清洗 DAG 并提交（审批可由项目 etl_auto_approve 自动通过）。
     */
    private boolean autoWarehousePipelineAfterAsk = true;
    /**
     * 为 {@code true} 时：探索问数落在 ODS 后仍强制跑入仓管道（多次调用 LLM，易触发 API 限流）。
     * 默认 {@code false}：ODS 探索问数（含 JOIN）出图后不再自动建仓，演示/即席分析可直接用 ODS 结果。
     */
    private boolean autoWarehousePipelineAfterOdsExplore = false;
    /**
     * 为 true 时：仅当问数管线标记 {@code askRequiresWarehouse} 或分层未就绪且用户开启 autoCreateWarehouse 才触发入仓管道。
     */
    private boolean requiresWarehouseFromPipelineOnly = true;
    /**
     * 为 false 时：禁止 server 侧 {@code AskWarehouseEtlFollowUpService} 直跑 Flow，改由 Harness Agent 链。
     */
    private boolean serverWarehousePipeline = false;
}