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
}