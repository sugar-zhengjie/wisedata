package com.wisedata.core.semantic.osi;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.wisedata.common.context.ProjectContextHolder;
import com.wisedata.common.enums.MetricExpressionKind;
import com.wisedata.core.entity.SemMetric;
import com.wisedata.core.entity.SemMetricDependency;
import com.wisedata.core.mapper.SemMetricDependencyMapper;
import com.wisedata.core.mapper.SemMetricMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataAccessException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

@Slf4j
@Service
@RequiredArgsConstructor
public class MetricDependencyService {

    private static final Pattern METRIC_REF = Pattern.compile("\\{\\{\\s*metric:([a-zA-Z0-9_.-]+)\\s*\\}\\}");

    private final SemMetricDependencyMapper dependencyMapper;
    private final SemMetricMapper metricMapper;
    private final ObjectMapper objectMapper;

    @Transactional
    public void syncFromMetric(SemMetric metric) {
        if (metric == null || metric.getId() == null) {
            return;
        }
        try {
            long projectId = ProjectContextHolder.requireProjectId();
            dependencyMapper.delete(new LambdaQueryWrapper<SemMetricDependency>()
                    .eq(SemMetricDependency::getProjectId, projectId)
                    .eq(SemMetricDependency::getMetricId, metric.getId()));
            List<SemMetricDependency> deps = extractDependencies(projectId, metric);
            for (SemMetricDependency dep : deps) {
                dependencyMapper.insert(dep);
            }
        } catch (DataAccessException ex) {
            if (missingMetricDependencyTable(ex)) {
                log.warn("sem_metric_dependency table missing; skip dependency sync metricId={}. "
                        + "Apply db/schema-migration-sem-metric-dependency.sql", metric.getId());
                return;
            }
            throw ex;
        }
    }

    private static boolean missingMetricDependencyTable(Throwable ex) {
        for (Throwable t = ex; t != null; t = t.getCause()) {
            String msg = t.getMessage();
            if (msg != null && msg.contains("sem_metric_dependency")) {
                return true;
            }
        }
        return false;
    }

    public List<SemMetricDependency> listForMetric(Long metricId) {
        return dependencyMapper.selectList(new LambdaQueryWrapper<SemMetricDependency>()
                .eq(SemMetricDependency::getProjectId, ProjectContextHolder.requireProjectId())
                .eq(SemMetricDependency::getMetricId, metricId));
    }

    private List<SemMetricDependency> extractDependencies(long projectId, SemMetric metric) {
        List<SemMetricDependency> out = new ArrayList<>();
        MetricExpressionKind kind = MetricExpressionKind.from(metric.getExpressionKind());
        if (kind == MetricExpressionKind.WINDOW) {
            String baseCode = readJsonText(metric.getExpressionJson(), "baseMetricCode");
            addDep(projectId, metric.getId(), baseCode, out);
            return out;
        }
        if (kind == MetricExpressionKind.COMPOSE || isCompositeType(metric)) {
            String expr = readJsonText(metric.getExpressionJson(), "expr");
            if (!StringUtils.hasText(expr) && metric.getFormula() != null) {
                expr = metric.getFormula();
            }
            Set<String> codes = new HashSet<>();
            if (StringUtils.hasText(expr)) {
                Matcher m = METRIC_REF.matcher(expr);
                while (m.find()) {
                    codes.add(m.group(1));
                }
            }
            for (String code : codes) {
                addDep(projectId, metric.getId(), code, out);
            }
        }
        if (metric.getBaseMetricId() != null) {
            SemMetric base = metricMapper.selectById(metric.getBaseMetricId());
            if (base != null) {
                addDep(projectId, metric.getId(), base.getCode(), out);
            }
        }
        return out;
    }

    private static boolean isCompositeType(SemMetric metric) {
        return "COMPOSITE".equalsIgnoreCase(metric.getMetricType());
    }

    private void addDep(long projectId, Long metricId, String code, List<SemMetricDependency> out) {
        if (!StringUtils.hasText(code)) {
            return;
        }
        SemMetric ref = metricMapper.selectOne(new LambdaQueryWrapper<SemMetric>()
                .eq(SemMetric::getProjectId, projectId)
                .eq(SemMetric::getCode, code)
                .last("LIMIT 1"));
        SemMetricDependency d = new SemMetricDependency();
        d.setProjectId(projectId);
        d.setMetricId(metricId);
        d.setDependsOnMetricCode(code);
        d.setDependsOnMetricId(ref != null ? ref.getId() : null);
        d.setDependencyRole("INPUT");
        out.add(d);
    }

    private String readJsonText(String json, String field) {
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