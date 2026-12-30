package com.wisedata.core.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

@Data
@Component
@ConfigurationProperties(prefix = "wisedata.harness")
public class HarnessProperties {
    private boolean enabled = true;
    private int ingestPoolSize = 4;
    private int analyticsRowLimit = 500;
    private Security security = new Security();
    private Eval eval = new Eval();
    /** 问数响应后按 AgentCommand 链式调用 ETL 等 Agent */
    private boolean agentChainEnabled = true;
    /** Harness 多 Agent 循环（handoff / 命令 / 事件续跑） */
    private boolean loopEnabled = true;
    private int loopMaxDepth = 8;
    /** 连续相同 loop 步指纹达到该次数时判定无进展并停止（1 = 连续 2 步相同即停） */
    private int loopMaxSameStepStreak = 1;
    private Concurrency concurrency = new Concurrency();

    @Data
    public static class Security {
        private boolean inputGuardrailEnabled = true;
        private boolean outputGuardrailEnabled = true;
        private boolean sqlSafetyEnabled = true;
        private boolean intentValidationEnabled = true;
        private boolean oboEnforced = true;
        private int rateLimitPerMinute = 120;
        /** apiKey -> scopes (read, write, admin, etl:run, semantic:publish) */
        private java.util.Map<String, java.util.List<String>> apiKeyScopes = new java.util.HashMap<>();
        private boolean tripleFactorConfirmationEnabled = true;
        private boolean outputExfiltrationBlockEnabled = true;
    }

    @Data
    public static class Eval {
        private boolean enabled = true;
        private boolean recordTokenEstimate = true;
    }

    @Data
    public static class Concurrency {
        /** 全集群单实例内同时运行的 Agent 轮次 */
        private int maxConcurrentRuns = 8;
        /** 单项目同时运行的 Agent 轮次 */
        private int maxConcurrentRunsPerProject = 4;
        /** 同一会话已有运行时，最多等待多久再拒绝 */
        private long sessionLockWaitMs = 15_000;
        /** 全局/项目配额满时最多等待多久再拒绝 */
        private long admissionWaitMs = 3_000;
        private int ssePoolSize = 8;
        private int sseQueueCapacity = 32;
    }
}