package com.wisedata.server.warehouse;

import com.wisedata.common.enums.EtlFlowStatus;
import com.wisedata.core.entity.ConversationMessage;
import com.wisedata.core.entity.EtlFlow;
import com.wisedata.core.analytics.BiReportIntent;
import com.wisedata.core.analytics.dto.ChartSpec;
import com.wisedata.core.mapper.EtlFlowMapper;
import com.wisedata.harness.session.HarnessSessionService;
import com.wisedata.server.bi.BiChartService;
import com.wisedata.harness.workflow.WorkflowTimelineService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.util.List;
import java.util.Map;

/**
 * 问数业务步骤按 ETL 流程真实状态对齐。治理审批通过后，不再停在「请提交审批」。
 */
@Service
@RequiredArgsConstructor
public class WorkflowStepSyncService {

    private final HarnessSessionService harnessSessionService;
    private final WorkflowTimelineService workflowTimelineService;
    private final EtlFlowMapper etlFlowMapper;
    private final BiChartService biChartService;

    public void syncFromFlow(String sessionKey) {
        if (!StringUtils.hasText(sessionKey)) {
            return;
        }
        settleChartStep(sessionKey);
        List<Map<String, Object>> steps = workflowTimelineService.timeline(sessionKey);
        if (steps.isEmpty()) {
            return;
        }
        Long flowId = flowIdFrom(steps, harnessSessionService.getSlots(sessionKey));
        if (flowId == null) {
            return;
        }
        EtlFlow flow = etlFlowMapper.selectById(flowId);
        if (flow == null || flow.getStatus() == null) {
            return;
        }
        EtlFlowStatus status;
        try {
            status = EtlFlowStatus.from(flow.getStatus());
        } catch (IllegalArgumentException ex) {
            return;
        }
        String approval = stepStatus(steps, "approval");
        String etl = stepStatus(steps, "etl_run");
        boolean etlSettled = "success".equals(etl) || "failed".equals(etl) || "running".equals(etl);
        Map<String, Object> meta = Map.of("flowId", flowId);

        if (status == EtlFlowStatus.PENDING_APPROVAL) {
            if (!"waiting_user".equals(approval) || !"已提交，请在治理审批中通过".equals(stepSummary(steps, "approval"))) {
                workflowTimelineService.updateStep(sessionKey, "approval", "waiting_user",
                        "已提交，请在治理审批中通过", meta);
            }
            return;
        }
        if (status == EtlFlowStatus.REJECTED) {
            if (!"failed".equals(approval)) {
                workflowTimelineService.updateStep(sessionKey, "approval", "failed",
                        "审批已驳回，请改画布后重新提交", meta);
            }
            return;
        }
        if (status != EtlFlowStatus.APPROVED || etlSettled) {
            return;
        }
        if (!"success".equals(approval)) {
            workflowTimelineService.updateStep(sessionKey, "approval", "success", "已审批通过", meta);
        }
        if (!"waiting_user".equals(etl)) {
            workflowTimelineService.updateStep(sessionKey, "etl_run", "waiting_user",
                    "已审批通过，请打开画布执行全量运行", meta);
        }
    }

    private void settleChartStep(String sessionKey) {
        List<Map<String, Object>> steps = workflowTimelineService.timeline(sessionKey);
        String status = stepStatus(steps, "analytics_chart");
        String summary = stepSummary(steps, "analytics_chart");
        boolean missing = "running".equals(status)
                || (summary != null && (summary.contains("没有图表") || summary.contains("没有报表")));
        if (!missing) {
            return;
        }
        List<ConversationMessage> messages = harnessSessionService.listMessages(sessionKey);
        boolean resumed = messages.stream().anyMatch(m -> containsEvent(m, "analytics_resumed"));
        boolean chart = messages.stream().anyMatch(m -> containsEvent(m, "chart_spec"));
        if ("running".equals(status) && !resumed && !chart) {
            return;
        }
        if (!chart) {
            ChartSpec saved = biChartService.ensureChartSaved(sessionKey);
            chart = saved != null;
        }
        if (chart) {
            Object pending = harnessSessionService.getSlots(sessionKey).get("plannerPendingQuestion");
            BiReportIntent intent = BiReportIntent.parse(pending != null ? pending.toString() : null);
            String nextSummary = intent.specified()
                    ? "已按提示制作报表（" + intent.describe() + "），请到 BI 报表查看"
                    : "未指定报表，已按当前结果自动匹配，请到 BI 报表查看";
            workflowTimelineService.updateStep(sessionKey, "analytics_chart", "success", nextSummary, Map.of());
        }
    }

    private static boolean containsEvent(ConversationMessage message, String type) {
        return message.getEventsJson() != null && message.getEventsJson().contains("\"" + type + "\"");
    }

    private static Long flowIdFrom(List<Map<String, Object>> steps, Map<String, Object> slots) {
        for (String id : List.of("etl_run", "approval", "etl_draft")) {
            Long fromStep = longVal(meta(steps, id).get("flowId"));
            if (fromStep != null) {
                return fromStep;
            }
        }
        return longVal(slots.get("plannerFlowId"));
    }

    private static Map<String, Object> meta(List<Map<String, Object>> steps, String id) {
        for (Map<String, Object> s : steps) {
            if (id.equals(s.get("id")) && s.get("meta") instanceof Map<?, ?> raw) {
                @SuppressWarnings("unchecked")
                Map<String, Object> meta = (Map<String, Object>) raw;
                return meta;
            }
        }
        return Map.of();
    }

    private static String stepStatus(List<Map<String, Object>> steps, String id) {
        for (Map<String, Object> s : steps) {
            if (id.equals(s.get("id")) && s.get("status") != null) {
                return s.get("status").toString();
            }
        }
        return "";
    }

    private static String stepSummary(List<Map<String, Object>> steps, String id) {
        for (Map<String, Object> s : steps) {
            if (id.equals(s.get("id")) && s.get("summary") != null) {
                return s.get("summary").toString();
            }
        }
        return "";
    }

    private static Long longVal(Object o) {
        if (o instanceof Number n) {
            return n.longValue();
        }
        if (o != null) {
            try {
                return Long.parseLong(o.toString());
            } catch (NumberFormatException ignored) {
                return null;
            }
        }
        return null;
    }
}
