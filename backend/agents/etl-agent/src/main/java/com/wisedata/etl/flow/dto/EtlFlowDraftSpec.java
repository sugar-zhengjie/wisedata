package com.wisedata.etl.flow.dto;

import com.wisedata.core.warehouse.dto.WarehouseBuildPlan;
import lombok.Builder;
import lombok.Data;

import java.util.List;

/**
 * 生成 ETL 草案的规范输入。问数建仓与 ETL 页 AI 规划应使用同一套字段，以保证同输入同构图逻辑。
 * <p>
 * 独立运行：
 * <ul>
 *   <li>问数：{@code plan} 来自会话已存 {@link WarehouseBuildPlan}（就绪评估结果），可不传 {@code datasetIds}。</li>
 *   <li>ETL AI：{@code plan} 可为 null，由 {@link com.wisedata.core.warehouse.WarehouseBuildPlanService} 按问数同款规则解析。</li>
 * </ul>
 */
@Data
@Builder(toBuilder = true)
public class EtlFlowDraftSpec {

    private String userMessage;
    /** 与问数就绪评估一致的 RAG 检索句；null 表示用 userMessage */
    private String ragSearchQuery;
    /** 非 null 时直接使用，不再重算规划（问数确认建仓必须带会话 plan） */
    private WarehouseBuildPlan plan;
    /** 画布 INPUT 绑定；null 时回退 plan.startDatasetId */
    private List<Long> datasetIds;
    private String flowName;
    private String sourceSessionKey;
    private Long flowId;
    private FlowSaveRequest currentGraph;
    private String traceId;
    /** 全量替换：不把 currentGraph 交给 LLM */
    private Boolean replaceGraph;
}