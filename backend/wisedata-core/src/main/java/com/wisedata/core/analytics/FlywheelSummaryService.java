package com.wisedata.core.analytics;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.wisedata.common.context.ProjectContextHolder;
import com.wisedata.common.web.PageQuery;
import com.wisedata.common.web.PageResult;
import com.wisedata.core.entity.AnalyticsAskEvent;
import com.wisedata.core.entity.FlywheelGoldenRun;
import com.wisedata.core.entity.FlywheelInsight;
import com.wisedata.core.mapper.AnalyticsAskEventMapper;
import com.wisedata.core.mapper.FlywheelGoldenRunMapper;
import com.wisedata.core.mapper.FlywheelInsightMapper;
import com.wisedata.core.persistence.MapperPage;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Service
@RequiredArgsConstructor
public class FlywheelSummaryService {

    private final AnalyticsAskEventMapper eventMapper;
    private final FlywheelInsightMapper insightMapper;
    private final FlywheelGoldenRunMapper goldenRunMapper;
    private final ObjectMapper objectMapper;

    public Map<String, Object> summary(int days) {
        int window = days <= 0 ? 7 : days;
        long projectId = ProjectContextHolder.requireProjectId();
        LocalDateTime since = LocalDateTime.now().minusDays(window);

        List<AnalyticsAskEvent> asks = eventMapper.selectList(new LambdaQueryWrapper<AnalyticsAskEvent>()
                .eq(AnalyticsAskEvent::getProjectId, projectId)
                .eq(AnalyticsAskEvent::getEventType, FlywheelEventRecorder.TYPE_ASK)
                .ge(AnalyticsAskEvent::getCreatedAt, since));
        int askTotal = asks.size();
        int clarify = 0;
        int dslHit = 0;
        int verified = 0;
        for (AnalyticsAskEvent e : asks) {
            if ("CLARIFY".equals(e.getOutcome())) {
                clarify++;
            }
            if (e.getMetricCode() != null && !e.getMetricCode().isBlank()) {
                dslHit++;
            }
            if (e.getVerifiedMatch() != null && !"none".equalsIgnoreCase(e.getVerifiedMatch())) {
                verified++;
            }
        }

        Long openInsights = insightMapper.selectCount(new LambdaQueryWrapper<FlywheelInsight>()
                .eq(FlywheelInsight::getProjectId, projectId)
                .eq(FlywheelInsight::getStatus, "OPEN"));

        FlywheelGoldenRun latestGolden = goldenRunMapper.selectOne(new LambdaQueryWrapper<FlywheelGoldenRun>()
                .eq(FlywheelGoldenRun::getProjectId, projectId)
                .orderByDesc(FlywheelGoldenRun::getId)
                .last("LIMIT 1"));

        Map<String, Object> out = new LinkedHashMap<>();
        out.put("windowDays", window);
        out.put("askTotal", askTotal);
        out.put("clarifyRate", askTotal == 0 ? 0.0 : (double) clarify / askTotal);
        out.put("dslHitRate", askTotal == 0 ? 0.0 : (double) dslHit / askTotal);
        out.put("verifiedHitRate", askTotal == 0 ? 0.0 : (double) verified / askTotal);
        out.put("openInsights", openInsights == null ? 0 : openInsights);
        if (latestGolden != null) {
            out.put("lastGoldenPassRate", latestGolden.getPassRate());
            out.put("lastGoldenAt", latestGolden.getCreatedAt());
        }
        out.put("planStageCounts", planStageCounts(projectId, since));
        return out;
    }

    private Map<String, Integer> planStageCounts(long projectId, LocalDateTime since) {
        List<AnalyticsAskEvent> stages = eventMapper.selectList(new LambdaQueryWrapper<AnalyticsAskEvent>()
                .eq(AnalyticsAskEvent::getProjectId, projectId)
                .eq(AnalyticsAskEvent::getEventType, FlywheelEventRecorder.TYPE_PLAN_STAGE)
                .ge(AnalyticsAskEvent::getCreatedAt, since));
        Map<String, Integer> counts = new LinkedHashMap<>();
        for (AnalyticsAskEvent e : stages) {
            String stage = readPlanStage(e.getMetaJson());
            if (stage == null) {
                stage = "unknown";
            }
            counts.merge(stage, 1, Integer::sum);
        }
        return counts;
    }

    private String readPlanStage(String metaJson) {
        if (!StringUtils.hasText(metaJson)) {
            return null;
        }
        try {
            JsonNode root = objectMapper.readTree(metaJson);
            JsonNode n = root.get("planStage");
            return n == null ? null : n.asText();
        } catch (Exception e) {
            return null;
        }
    }

    public PageResult<AnalyticsAskEvent> pageEvents(PageQuery query) {
        return MapperPage.select(eventMapper, new LambdaQueryWrapper<AnalyticsAskEvent>()
                .eq(AnalyticsAskEvent::getProjectId, ProjectContextHolder.requireProjectId())
                .orderByDesc(AnalyticsAskEvent::getId), query);
    }

    public PageResult<FlywheelInsight> pageInsights(PageQuery query, String status) {
        var q = new LambdaQueryWrapper<FlywheelInsight>()
                .eq(FlywheelInsight::getProjectId, ProjectContextHolder.requireProjectId())
                .orderByDesc(FlywheelInsight::getUpdatedAt);
        if (status != null && !status.isBlank()) {
            q.eq(FlywheelInsight::getStatus, status);
        }
        return MapperPage.select(insightMapper, q, query);
    }
}