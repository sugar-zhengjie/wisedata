package com.wisedata.server.governance;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.wisedata.core.analytics.SemanticQueryCompiler;
import com.wisedata.core.analytics.dto.AnalyticsQuery;
import com.wisedata.core.analytics.dto.CompileOutcome;
import com.wisedata.core.entity.EtlFlow;
import com.wisedata.core.entity.GovApproval;
import com.wisedata.core.entity.SemMetric;
import com.wisedata.core.governance.dto.GovApprovalReviewView;
import com.wisedata.core.mapper.EtlFlowMapper;
import com.wisedata.core.mapper.SemMetricMapper;
import com.wisedata.harness.session.FlowAnalyticsQuerySlots;
import com.wisedata.harness.session.HarnessSessionService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.util.Map;

@Service
@RequiredArgsConstructor
public class GovApprovalReviewService {

    private final SemMetricMapper metricMapper;
    private final EtlFlowMapper flowMapper;
    private final SemanticQueryCompiler semanticQueryCompiler;
    private final HarnessSessionService harnessSessionService;
    private final ObjectMapper objectMapper;

    public GovApprovalReviewView build(GovApproval approval) {
        if (approval == null) {
            return GovApprovalReviewView.builder().build();
        }
        GovApprovalReviewView fromSnapshot = fromPayloadJson(approval);
        if (fromSnapshot != null && StringUtils.hasText(fromSnapshot.getDslJson())) {
            fromSnapshot.setApproval(approval);
            return fromSnapshot;
        }
        return switch (approval.getTargetType() == null ? "" : approval.getTargetType()) {
            case "sem_metric" -> buildForMetric(approval);
            case "etl_flow" -> buildForEtlFlow(approval);
            default -> GovApprovalReviewView.builder()
                    .approval(approval)
                    .compileNote("该审批类型暂无问数 DSL 预览")
                    .build();
        };
    }

    private GovApprovalReviewView buildForMetric(GovApproval approval) {
        SemMetric metric = approval.getTargetId() == null ? null : metricMapper.selectById(approval.getTargetId());
        if (metric == null) {
            return GovApprovalReviewView.builder()
                    .approval(approval)
                    .compileNote("指标不存在")
                    .build();
        }
        AnalyticsQuery query = new AnalyticsQuery();
        query.setMetricId(metric.getId());
        query.setMetricCode(metric.getCode());
        query.setMetricName(metric.getName());
        Long datasetId = semanticQueryCompiler.datasetIdForMetric(metric.getCode());
        query.setDatasetId(datasetId);
        return finish(approval, metric.getName() + " (" + metric.getCode() + ")", query,
                "指标发布预览：基于已发布绑定生成的默认 DSL（无业务筛选）");
    }

    private GovApprovalReviewView buildForEtlFlow(GovApproval approval) {
        EtlFlow flow = approval.getTargetId() == null ? null : flowMapper.selectById(approval.getTargetId());
        if (flow == null) {
            return GovApprovalReviewView.builder()
                    .approval(approval)
                    .compileNote("ETL 流程不存在")
                    .build();
        }
        String sessionKey = StringUtils.hasText(flow.getSourceSessionKey())
                ? flow.getSourceSessionKey()
                : flow.getChatSessionKey();
        Map<String, Object> stored = StringUtils.hasText(sessionKey) && flow.getId() != null
                ? FlowAnalyticsQuerySlots.get(harnessSessionService, sessionKey, flow.getId())
                : null;
        if (stored != null && !stored.isEmpty()) {
            AnalyticsQuery query = objectMapper.convertValue(stored, AnalyticsQuery.class);
            String hint = query.getMetricCode() != null || query.getMetricId() != null
                    ? "来自问数建仓冻结的 AnalyticsQuery（按流程 #" + flow.getId() + "）"
                    : "问数原问题（审批时尚未执行 NL2SQL，仅问题文本）";
            return finish(approval, flow.getName(), query, hint);
        }
        Map<String, Object> slots = harnessSessionService.findSlotsOrEmpty(sessionKey);
        Object raw = slots.get("analyticsQuery");
        if (raw == null) {
            Object pending = slots.get("plannerPendingQuestion");
            Long plannerFlow = longVal(slots.get("plannerFlowId"));
            if (pending != null && flow.getId() != null && flow.getId().equals(plannerFlow)) {
                AnalyticsQuery query = new AnalyticsQuery();
                query.setQuestion(pending.toString());
                return finish(approval, flow.getName(), query, "问数原问题（建仓后待 ETL，尚未生成完整 DSL）");
            }
            return GovApprovalReviewView.builder()
                    .approval(approval)
                    .title(flow.getName())
                    .compileNote("该流程未关联问数 DSL。问数衍生流程会在生成草案时绑定原问题；提交审批后会写入快照。")
                    .build();
        }
        AnalyticsQuery query = objectMapper.convertValue(raw, AnalyticsQuery.class);
        return finish(approval, flow.getName(), query, "来自问数会话的 AnalyticsQuery DSL");
    }

    private GovApprovalReviewView finish(GovApproval approval, String title, AnalyticsQuery query, String hint) {
        String dslJson = prettyQuery(query);
        String sql = null;
        String note = hint;
        try {
            CompileOutcome compiled = "sem_metric".equals(approval.getTargetType())
                    ? semanticQueryCompiler.compileForGovernanceReview(query, true)
                    : semanticQueryCompiler.compile(query, true);
            if (compiled.isOk()) {
                sql = compiled.getSql();
            } else {
                note = hint + "；编译：" + compiled.getMessage();
            }
        } catch (Exception ex) {
            note = hint + "；编译异常：" + ex.getMessage();
        }
        return GovApprovalReviewView.builder()
                .approval(approval)
                .title(title)
                .dslJson(dslJson)
                .sqlPreview(sql)
                .compileNote(note)
                .build();
    }

    private GovApprovalReviewView fromPayloadJson(GovApproval approval) {
        if (!StringUtils.hasText(approval.getPayloadJson())) {
            return null;
        }
        try {
            @SuppressWarnings("unchecked")
            Map<String, Object> map = objectMapper.readValue(approval.getPayloadJson(), Map.class);
            return GovApprovalReviewView.builder()
                    .title(map.get("title") == null ? null : String.valueOf(map.get("title")))
                    .dslJson(map.get("dslJson") == null ? null : String.valueOf(map.get("dslJson")))
                    .sqlPreview(map.get("sqlPreview") == null ? null : String.valueOf(map.get("sqlPreview")))
                    .compileNote(map.get("compileNote") == null ? null : String.valueOf(map.get("compileNote")))
                    .build();
        } catch (Exception ex) {
            return null;
        }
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

    private String prettyQuery(AnalyticsQuery query) {
        try {
            return objectMapper.writerWithDefaultPrettyPrinter().writeValueAsString(query);
        } catch (Exception e) {
            return String.valueOf(query);
        }
    }
}