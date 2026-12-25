package com.wisedata.core.analytics;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.wisedata.common.context.ProjectContextHolder;
import com.wisedata.common.exception.BizException;
import com.wisedata.core.config.FlywheelProperties;
import com.wisedata.core.entity.AnalyticsAskEvent;
import com.wisedata.core.entity.FlywheelInsight;
import com.wisedata.core.flywheel.FlywheelActionType;
import com.wisedata.core.flywheel.FlywheelSuggestedAction;
import com.wisedata.core.mapper.AnalyticsAskEventMapper;
import com.wisedata.core.mapper.FlywheelInsightMapper;
import com.wisedata.core.project.ProjectResourceGuard;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

@Service
@RequiredArgsConstructor
public class FlywheelInsightService {

    public static final String TYPE_TERM_GAP = "TERM_GAP";
    public static final String TYPE_DQ_BLOCK = "DQ_BLOCK";
    public static final String TYPE_NEED_ETL = "NEED_ETL";
    public static final String TYPE_GOLDEN_FAIL = "GOLDEN_FAIL";
    public static final String TYPE_VERIFIED_PROMOTE = "VERIFIED_PROMOTE";

    public static final String ACTION_NONE = "NONE";
    public static final String ACTION_PENDING = "PENDING";
    public static final String ACTION_APPLIED = "APPLIED";
    public static final String ACTION_FAILED = "FAILED";
    public static final String ACTION_SKIPPED = "SKIPPED";

    private final AnalyticsAskEventMapper eventMapper;
    private final FlywheelInsightMapper insightMapper;
    private final FlywheelProperties properties;
    private final ObjectMapper objectMapper;

    public Map<String, Object> refresh() {
        long projectId = ProjectContextHolder.requireProjectId();
        LocalDateTime since = LocalDateTime.now().minusDays(properties.getInsightWindowDays());
        int created = 0;
        created += scanTermGaps(projectId, since);
        created += scanDqBlocks(projectId, since);
        created += scanNeedEtl(projectId, since);
        if (properties.isAutoPromoteVerified()) {
            created += scanVerifiedPromote(projectId, since);
        }
        return Map.of("refreshed", created, "windowDays", properties.getInsightWindowDays());
    }

    public FlywheelInsight get(long id) {
        FlywheelInsight insight = insightMapper.selectById(id);
        if (insight == null) {
            throw new BizException("insight not found");
        }
        ProjectResourceGuard.assertSameProject(insight.getProjectId(), "飞轮建议");
        return insight;
    }

    public FlywheelInsight dismiss(Long id) {
        FlywheelInsight insight = get(id);
        insight.setStatus("DISMISSED");
        insight.setUpdatedAt(LocalDateTime.now());
        insightMapper.updateById(insight);
        return insight;
    }

    public void recordGoldenFail(long projectId, double passRate, Long approvalId, Long jobId) {
        String refKey = "approval:" + (approvalId == null ? "job-" + jobId : approvalId);
        FlywheelSuggestedAction action = FlywheelSuggestedAction.builder()
                .actionType(FlywheelActionType.GOLDEN_RERUN)
                .approvalId(approvalId)
                .payload(Map.of("platformJobId", jobId))
                .build();
        upsert(projectId, TYPE_GOLDEN_FAIL, refKey,
                "Golden 回归未达阈值",
                String.format("通过率 %.2f，阈值 %.2f", passRate, properties.getGoldenPassRateThreshold()),
                1, action);
    }

    public void markActionResult(long insightId, String actionStatus, String error, String responseSummary) {
        FlywheelInsight row = insightMapper.selectById(insightId);
        if (row == null) {
            return;
        }
        row.setActionStatus(actionStatus);
        row.setLastActionAt(LocalDateTime.now());
        row.setLastError(error);
        row.setUpdatedAt(LocalDateTime.now());
        if (ACTION_APPLIED.equals(actionStatus) && TYPE_GOLDEN_FAIL.equals(row.getInsightType())) {
            row.setStatus("OPEN");
        }
        insightMapper.updateById(row);
    }

    private int scanTermGaps(long projectId, LocalDateTime since) {
        List<AnalyticsAskEvent> events = eventMapper.selectList(new LambdaQueryWrapper<AnalyticsAskEvent>()
                .eq(AnalyticsAskEvent::getProjectId, projectId)
                .ge(AnalyticsAskEvent::getCreatedAt, since)
                .eq(AnalyticsAskEvent::getOutcome, "CLARIFY"));
        Map<String, Integer> counts = new HashMap<>();
        Map<String, String> sampleQuestion = new HashMap<>();
        for (AnalyticsAskEvent e : events) {
            if (e.getQuestionHash() == null || !termHitsEmpty(e.getProvenanceJson())) {
                continue;
            }
            counts.merge(e.getQuestionHash(), 1, Integer::sum);
            sampleQuestion.putIfAbsent(e.getQuestionHash(), sampleQuestionFromEvent(e));
        }
        int n = 0;
        for (var entry : counts.entrySet()) {
            if (entry.getValue() >= properties.getTermGapRepeatThreshold()) {
                String hash = entry.getKey();
                FlywheelSuggestedAction action = FlywheelSuggestedAction.builder()
                        .actionType(FlywheelActionType.TERM_DRAFT)
                        .questionHash(hash)
                        .sampleQuestion(sampleQuestion.get(hash))
                        .build();
                upsert(projectId, TYPE_TERM_GAP, "hash:" + hash,
                        "重复澄清：建议补充业务术语",
                        "近 " + properties.getInsightWindowDays() + " 天同类问题澄清 "
                                + entry.getValue() + " 次，术语命中为空。",
                        entry.getValue(), action);
                n++;
            }
        }
        return n;
    }

    private int scanDqBlocks(long projectId, LocalDateTime since) {
        List<AnalyticsAskEvent> events = eventMapper.selectList(new LambdaQueryWrapper<AnalyticsAskEvent>()
                .eq(AnalyticsAskEvent::getProjectId, projectId)
                .ge(AnalyticsAskEvent::getCreatedAt, since)
                .eq(AnalyticsAskEvent::getDegradeCode, "DATA_QUALITY"));
        Map<Long, Integer> byDataset = new HashMap<>();
        for (AnalyticsAskEvent e : events) {
            if (e.getDatasetId() != null) {
                byDataset.merge(e.getDatasetId(), 1, Integer::sum);
            }
        }
        int n = 0;
        for (var entry : byDataset.entrySet()) {
            if (entry.getValue() >= properties.getDqBlockRepeatThreshold()) {
                FlywheelSuggestedAction action = FlywheelSuggestedAction.builder()
                        .actionType(FlywheelActionType.GOVERNANCE_VALIDATE)
                        .datasetId(entry.getKey())
                        .build();
                upsert(projectId, TYPE_DQ_BLOCK, "dataset:" + entry.getKey(),
                        "数据集 #" + entry.getKey() + " 多次 DQ 阻断",
                        "建议检查质量监控或重跑 ETL，累计阻断 " + entry.getValue() + " 次。",
                        entry.getValue(), action);
                n++;
            }
        }
        return n;
    }

    private int scanNeedEtl(long projectId, LocalDateTime since) {
        List<AnalyticsAskEvent> events = eventMapper.selectList(new LambdaQueryWrapper<AnalyticsAskEvent>()
                .eq(AnalyticsAskEvent::getProjectId, projectId)
                .ge(AnalyticsAskEvent::getCreatedAt, since)
                .eq(AnalyticsAskEvent::getEventType, FlywheelEventRecorder.TYPE_READINESS)
                .orderByDesc(AnalyticsAskEvent::getId));
        int needBuild = 0;
        AnalyticsAskEvent latest = null;
        for (AnalyticsAskEvent e : events) {
            String outcome = readMeta(e.getMetaJson(), "readinessOutcome");
            if (outcome != null && !"PROCEED".equals(outcome)) {
                needBuild++;
                if (latest == null) {
                    latest = e;
                }
            }
        }
        if (needBuild >= properties.getNeedEtlCountThreshold()) {
            FlywheelSuggestedAction.FlywheelSuggestedActionBuilder action = FlywheelSuggestedAction.builder()
                    .actionType(FlywheelActionType.WAREHOUSE_ETL_COMMAND);
            if (latest != null) {
                action.sessionKey(latest.getSessionKey());
            }
            upsert(projectId, TYPE_NEED_ETL, "readiness:need_build",
                    "建仓/就绪不足",
                    "近 " + properties.getInsightWindowDays() + " 天非 PROCEED 就绪评估 "
                            + needBuild + " 次，建议完成建仓或提交 ETL 审批。",
                    needBuild, action.build());
            return 1;
        }
        return 0;
    }

    private int scanVerifiedPromote(long projectId, LocalDateTime since) {
        List<AnalyticsAskEvent> events = eventMapper.selectList(new LambdaQueryWrapper<AnalyticsAskEvent>()
                .eq(AnalyticsAskEvent::getProjectId, projectId)
                .ge(AnalyticsAskEvent::getCreatedAt, since)
                .eq(AnalyticsAskEvent::getEventType, FlywheelEventRecorder.TYPE_ASK));
        Map<String, Integer> verifiedHits = new HashMap<>();
        for (AnalyticsAskEvent e : events) {
            if (e.getVerifiedMatch() == null || "none".equalsIgnoreCase(e.getVerifiedMatch())) {
                continue;
            }
            String key = e.getVerifiedMatch();
            verifiedHits.merge(key, 1, Integer::sum);
        }
        int n = 0;
        int threshold = properties.getVerifiedPromoteHitThreshold();
        for (var entry : verifiedHits.entrySet()) {
            if (entry.getValue() >= threshold) {
                FlywheelSuggestedAction action = FlywheelSuggestedAction.builder()
                        .actionType(FlywheelActionType.PROMOTE_VERIFIED_GOLDEN)
                        .payload(Map.of("verifiedKey", entry.getKey()))
                        .build();
                upsert(projectId, TYPE_VERIFIED_PROMOTE, "verified:" + entry.getKey(),
                        "高命中 Verified 问法可晋升 Golden",
                        "Verified 键 " + entry.getKey() + " 近窗命中 " + entry.getValue() + " 次。",
                        entry.getValue(), action);
                n++;
            }
        }
        return n;
    }

    private void upsert(long projectId, String type, String refKey, String title, String detail, int hits,
                        FlywheelSuggestedAction suggestedAction) {
        FlywheelInsight existing = insightMapper.selectOne(new LambdaQueryWrapper<FlywheelInsight>()
                .eq(FlywheelInsight::getProjectId, projectId)
                .eq(FlywheelInsight::getInsightType, type)
                .eq(FlywheelInsight::getRefKey, refKey)
                .last("LIMIT 1"));
        LocalDateTime now = LocalDateTime.now();
        String actionJson = writeActionJson(suggestedAction);
        if (existing == null) {
            FlywheelInsight row = new FlywheelInsight();
            row.setProjectId(projectId);
            row.setInsightType(type);
            row.setRefKey(refKey);
            row.setTitle(title);
            row.setDetail(detail);
            row.setStatus("OPEN");
            row.setHitCount(hits);
            row.setSuggestedActionJson(actionJson);
            row.setActionStatus(actionJson == null ? ACTION_NONE : ACTION_PENDING);
            row.setCreatedAt(now);
            row.setUpdatedAt(now);
            insightMapper.insert(row);
        } else if ("DISMISSED".equals(existing.getStatus())) {
            return;
        } else {
            existing.setTitle(title);
            existing.setDetail(detail);
            existing.setHitCount(hits);
            if (actionJson != null) {
                existing.setSuggestedActionJson(actionJson);
                if (existing.getActionStatus() == null
                        || ACTION_NONE.equals(existing.getActionStatus())
                        || ACTION_FAILED.equals(existing.getActionStatus())) {
                    existing.setActionStatus(ACTION_PENDING);
                }
            }
            existing.setUpdatedAt(now);
            insightMapper.updateById(existing);
        }
    }

    private String writeActionJson(FlywheelSuggestedAction action) {
        if (action == null || action.getActionType() == null) {
            return null;
        }
        try {
            return objectMapper.writeValueAsString(action);
        } catch (Exception e) {
            return null;
        }
    }

    public FlywheelSuggestedAction parseAction(FlywheelInsight insight) {
        if (insight == null || !StringUtils.hasText(insight.getSuggestedActionJson())) {
            return null;
        }
        try {
            return objectMapper.readValue(insight.getSuggestedActionJson(), FlywheelSuggestedAction.class);
        } catch (Exception e) {
            return null;
        }
    }

    private String sampleQuestionFromEvent(AnalyticsAskEvent e) {
        if (e.getMetaJson() != null) {
            String q = readMeta(e.getMetaJson(), "question");
            if (StringUtils.hasText(q)) {
                return q;
            }
        }
        return "问句样本 hash=" + e.getQuestionHash();
    }

    private boolean termHitsEmpty(String provenanceJson) {
        if (!StringUtils.hasText(provenanceJson)) {
            return true;
        }
        try {
            JsonNode root = objectMapper.readTree(provenanceJson);
            JsonNode hits = root.get("termHits");
            return hits == null || !hits.isArray() || hits.isEmpty();
        } catch (Exception e) {
            return true;
        }
    }

    private String readMeta(String metaJson, String field) {
        if (!StringUtils.hasText(metaJson)) {
            return null;
        }
        try {
            JsonNode root = objectMapper.readTree(metaJson);
            JsonNode n = root.get(field);
            return n == null ? null : n.asText();
        } catch (Exception e) {
            return null;
        }
    }
}