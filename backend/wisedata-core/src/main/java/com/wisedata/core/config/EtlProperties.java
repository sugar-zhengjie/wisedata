package com.wisedata.core.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.context.annotation.Configuration;

/**
 * ETL 运行配置，前缀 wisedata.etl。
 */
@Data
@Configuration
@ConfigurationProperties(prefix = "wisedata.etl")
public class EtlProperties {

    private int previewMaxRows = 100;
    private String tempTablePrefix = "etl_tmp_";
    private boolean requireApprovalForFull = true;
    private boolean reapprovalOnGraphChange = true;
    private boolean allowPreviewWithoutApproval = true;
    /**
     * 来自问数建仓（{@code source_session_key} / plan= 描述）且节点无结构化配置时，变换节点直接透传上游数据，不调 LLM。
     */
    private boolean passthroughAskWarehouseTransformNodes = true;
    /**
     * 运行期是否允许加工节点走 QueryClarify + EtlCleanAgent（每节点多轮 LLM）。默认关闭：仅按 node_config_json 本地直算。
     */
    private boolean allowRuntimeAgentTransform = false;
    /** EtlCleanAgent ReAct 最大步数 */
    private int cleanAgentMaxSteps = 8;
    /** 同节点多轮清洗是否启用 MemorySaver */
    private boolean cleanAgentCheckpointEnabled = false;
}
