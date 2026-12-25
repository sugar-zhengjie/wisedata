package com.wisedata.server.warehouse;

import com.wisedata.common.exception.BizException;
import com.wisedata.core.warehouse.dto.WarehouseBuildPlan;
import com.wisedata.etl.flow.EtlFlowGraphMaterializer;
import com.wisedata.etl.flow.FlowService;
import com.wisedata.harness.session.FlowAnalyticsQuerySlots;
import com.wisedata.harness.session.HarnessSessionService;
import com.wisedata.harness.session.SessionFlowSlots;
import com.wisedata.harness.workflow.WorkflowTimelineService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.LinkedHashMap;
import java.util.Map;

@Service
@RequiredArgsConstructor
public class WorkflowPlanRegenerateService {

    private final WorkflowTimelineService workflowTimelineService;
    private final HarnessSessionService harnessSessionService;
    private final EtlFlowGraphMaterializer etlFlowGraphMaterializer;
    private final FlowService flowService;

    public Map<String, Object> patchPlan(String sessionKey, Map<String, Object> patch) {
        workflowTimelineService.savePlanDraft(sessionKey, patch);
        return Map.of("planDraft", workflowTimelineService.getPlanDraft(sessionKey));
    }

  public Map<String, Object> regenerateFlow(String sessionKey) {
        Map<String, Object> draft = workflowTimelineService.getPlanDraft(sessionKey);
        if (draft.isEmpty()) {
            throw new BizException("当前会话没有可编辑的建仓规划");
        }
        WarehouseBuildPlan plan = workflowTimelineService.planFromDraft(draft);
        if (plan == null) {
            throw new BizException("规划数据无效");
        }
        Object pending = harnessSessionService.getSlots(sessionKey).get("plannerPendingQuestion");
        String userMessage = pending != null ? pending.toString() : "问数建仓";
        Object flowSlot = harnessSessionService.getSlots(sessionKey).get("plannerFlowId");
        Long flowId = flowSlot instanceof Number n ? n.longValue() : null;
        var flow = etlFlowGraphMaterializer.saveWarehouseDraft(
                plan, userMessage, "问数建仓-" + sessionKey, sessionKey, flowId, plan.getStartDatasetId());
        SessionFlowSlots.track(harnessSessionService, sessionKey, flow.getId());
        FlowAnalyticsQuerySlots.bindQuestion(harnessSessionService, sessionKey, flow.getId(), userMessage);
        harnessSessionService.mergeSlots(sessionKey, Map.of(
                "plannerFlowId", flow.getId(),
                "activeFlowId", flow.getId()));
        workflowTimelineService.updateStep(sessionKey, "etl_draft", "success",
                "已根据修订规划重新生成 DAG #" + flow.getId(),
                Map.of("flowId", flow.getId()));
        workflowTimelineService.updateStep(sessionKey, "approval", "waiting_user",
                "请在画布审改后提交审批并 FULL 运行", Map.of("flowId", flow.getId()));
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("flowId", flow.getId());
        out.put("link", "/etl/flows/" + flow.getId());
        return out;
    }
}