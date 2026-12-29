package com.wisedata.core.semantic.osi;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.wisedata.common.context.ProjectContextHolder;
import com.wisedata.common.enums.MetricExpressionKind;
import com.wisedata.common.enums.SemanticModelRunType;
import com.wisedata.common.enums.SemanticStatus;
import com.wisedata.core.entity.SemDerivedDataset;
import com.wisedata.core.entity.SemMetric;
import com.wisedata.core.entity.SemModelRun;
import com.wisedata.core.mapper.SemDerivedDatasetMapper;
import com.wisedata.core.mapper.SemMetricMapper;
import com.wisedata.core.mapper.SemModelRunMapper;
import com.wisedata.core.semantic.MetricModelValidator;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

@Service
@RequiredArgsConstructor
public class SemanticModelValidateService {

    private final SemMetricMapper metricMapper;
    private final SemDerivedDatasetMapper derivedDatasetMapper;
    private final MetricModelValidator metricModelValidator;
    private final MetricDependencyService metricDependencyService;
    private final SemModelRunMapper modelRunMapper;
    private final ObjectMapper objectMapper;

    @Transactional
    public Map<String, Object> validate(String scope, String ref) {
        long projectId = ProjectContextHolder.requireProjectId();
        SemModelRun run = new SemModelRun();
        run.setProjectId(projectId);
        run.setRunType(SemanticModelRunType.VALIDATE.name());
        run.setScopeRef(ref == null ? scope : scope + ":" + ref);
        run.setStatus("RUNNING");
        run.setStartedAt(LocalDateTime.now());
        run.setCreatedAt(LocalDateTime.now());
        modelRunMapper.insert(run);

        List<String> issues = new ArrayList<>();
        try {
            if ("all".equalsIgnoreCase(scope) || scope == null || scope.isBlank()) {
                validateAll(projectId, issues);
            } else if ("dataset".equalsIgnoreCase(scope) && StringUtils.hasText(ref)) {
                validateDatasetCode(ref, issues);
            } else if ("metric".equalsIgnoreCase(scope) && StringUtils.hasText(ref)) {
                validateMetricCode(ref, issues);
            } else {
                validateAll(projectId, issues);
            }
            run.setStatus(issues.isEmpty() ? "OK" : "WARN");
            run.setSummaryJson(objectMapper.writeValueAsString(Map.of("issueCount", issues.size(), "issues", issues)));
        } catch (Exception ex) {
            run.setStatus("FAIL");
            run.setErrorMsg(ex.getMessage());
        }
        run.setFinishedAt(LocalDateTime.now());
        modelRunMapper.updateById(run);
        return Map.of("runId", run.getId(), "status", run.getStatus(), "issues", issues);
    }

    private void validateAll(long projectId, List<String> issues) {
        List<SemMetric> metrics = metricMapper.selectList(new LambdaQueryWrapper<SemMetric>()
                .eq(SemMetric::getProjectId, projectId));
        for (SemMetric m : metrics) {
            validateMetric(m, issues);
        }
        List<SemDerivedDataset> derived = derivedDatasetMapper.selectList(new LambdaQueryWrapper<SemDerivedDataset>()
                .eq(SemDerivedDataset::getProjectId, projectId));
        for (SemDerivedDataset d : derived) {
            if (!StringUtils.hasText(d.getCode())) {
                issues.add("derived_dataset missing code id=" + d.getId());
            }
        }
    }

    private void validateDatasetCode(String code, List<String> issues) {
        SemDerivedDataset d = derivedDatasetMapper.selectOne(new LambdaQueryWrapper<SemDerivedDataset>()
                .eq(SemDerivedDataset::getProjectId, ProjectContextHolder.requireProjectId())
                .eq(SemDerivedDataset::getCode, code)
                .last("LIMIT 1"));
        if (d == null) {
            issues.add("derived dataset not found: " + code);
            return;
        }
        List<SemMetric> metrics = metricMapper.selectList(new LambdaQueryWrapper<SemMetric>()
                .eq(SemMetric::getDerivedDatasetId, d.getId()));
        for (SemMetric m : metrics) {
            validateMetric(m, issues);
        }
    }

    private void validateMetricCode(String code, List<String> issues) {
        SemMetric m = metricMapper.selectOne(new LambdaQueryWrapper<SemMetric>()
                .eq(SemMetric::getProjectId, ProjectContextHolder.requireProjectId())
                .eq(SemMetric::getCode, code)
                .last("LIMIT 1"));
        if (m == null) {
            issues.add("metric not found: " + code);
            return;
        }
        validateMetric(m, issues);
    }

    private void validateMetric(SemMetric m, List<String> issues) {
        try {
            metricModelValidator.normalizeDraft(m);
            if (SemanticStatus.PUBLISHED.name().equals(m.getStatus())) {
                metricModelValidator.validateForPublish(m);
            }
        } catch (Exception ex) {
            issues.add(m.getCode() + ": " + ex.getMessage());
        }
        MetricExpressionKind kind = MetricExpressionKind.from(m.getExpressionKind());
        if (kind == MetricExpressionKind.COMPOSE || kind == MetricExpressionKind.WINDOW) {
            for (var dep : metricDependencyService.listForMetric(m.getId())) {
                if (dep.getDependsOnMetricId() == null && dep.getDependsOnMetricCode() != null) {
                    issues.add(m.getCode() + ": unresolved dependency " + dep.getDependsOnMetricCode());
                }
            }
            if (kind == MetricExpressionKind.WINDOW) {
                String base = readJson(m.getExpressionJson(), "baseMetricCode");
                if (!StringUtils.hasText(base)) {
                    issues.add(m.getCode() + ": window missing baseMetricCode");
                }
            }
        }
        if ("COMPOSITE".equalsIgnoreCase(m.getMetricType()) && !StringUtils.hasText(m.getExpressionJson())) {
            issues.add(m.getCode() + ": composite missing expression_json");
        }
        Set<Long> seen = new HashSet<>();
        if (hasDepCycle(m.getId(), seen)) {
            issues.add(m.getCode() + ": dependency cycle detected");
        }
    }

    private boolean hasDepCycle(Long metricId, Set<Long> visiting) {
        if (metricId == null || !visiting.add(metricId)) {
            return metricId != null;
        }
        for (var dep : metricDependencyService.listForMetric(metricId)) {
            if (dep.getDependsOnMetricId() != null && hasDepCycle(dep.getDependsOnMetricId(), visiting)) {
                return true;
            }
        }
        visiting.remove(metricId);
        return false;
    }

    private String readJson(String json, String field) {
        if (!StringUtils.hasText(json)) {
            return null;
        }
        try {
            JsonNode node = objectMapper.readTree(json);
            return node.path(field).asText(null);
        } catch (Exception ex) {
            return null;
        }
    }
}