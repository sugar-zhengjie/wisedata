package com.wisedata.core.semantic.osi;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.wisedata.common.context.ProjectContextHolder;
import com.wisedata.common.enums.MetricExpressionKind;
import com.wisedata.common.enums.SemanticModelRunType;
import com.wisedata.common.exception.BizException;
import com.wisedata.core.analytics.AnalyticsExecutionService;
import com.wisedata.core.analytics.dto.AnalyticsQuery;
import com.wisedata.core.entity.SemMetric;
import com.wisedata.core.entity.SemModelRun;
import com.wisedata.core.mapper.SemMetricMapper;
import com.wisedata.core.mapper.SemModelRunMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

@Service
@RequiredArgsConstructor
public class AttributionEngine {

    private static final Pattern METRIC_REF = Pattern.compile("\\{\\{\\s*metric:([a-zA-Z0-9_.-]+)\\s*\\}\\}");

    private final SemMetricMapper metricMapper;
    private final MetricDependencyService metricDependencyService;
    private final AnalyticsExecutionService analyticsExecutionService;
    private final SemModelRunMapper modelRunMapper;
    private final ObjectMapper objectMapper;

    @Transactional
    public Map<String, Object> attributeMetrics(String metricCode, String baselineStart, String currentStart,
                                                String timeColumn) {
        SemMetric metric = requirePublished(metricCode);
        SemModelRun run = startRun(metricCode, SemanticModelRunType.ATTRIBUTION.name());

        Double baseline = scalarValue(metric, baselineStart, baselineStart, timeColumn);
        Double current = scalarValue(metric, currentStart, currentStart, timeColumn);
        double delta = current - baseline;

        List<Map<String, Object>> contributions = new ArrayList<>();
        MetricExpressionKind kind = MetricExpressionKind.from(metric.getExpressionKind());
        if (kind == MetricExpressionKind.COMPOSE || "COMPOSITE".equalsIgnoreCase(metric.getMetricType())) {
            contributions.addAll(decomposeCompose(metric, baseline, current, timeColumn));
        } else {
            for (var dep : metricDependencyService.listForMetric(metric.getId())) {
                String code = dep.getDependsOnMetricCode();
                if (!StringUtils.hasText(code) && dep.getDependsOnMetricId() != null) {
                    SemMetric ref = metricMapper.selectById(dep.getDependsOnMetricId());
                    code = ref != null ? ref.getCode() : null;
                }
                if (!StringUtils.hasText(code)) {
                    continue;
                }
                Double b = scalarValue(requirePublished(code), baselineStart, baselineStart, timeColumn);
                Double c = scalarValue(requirePublished(code), currentStart, currentStart, timeColumn);
                Map<String, Object> row = new LinkedHashMap<>();
                row.put("metricCode", code);
                row.put("baseline", b);
                row.put("current", c);
                row.put("delta", c - b);
                contributions.add(row);
            }
        }

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("metricCode", metricCode);
        result.put("baseline", baseline);
        result.put("current", current);
        result.put("delta", delta);
        result.put("contributions", contributions);
        finishRun(run, result);
        return result;
    }

    public Map<String, Object> attributeDimensions(String metricCode, List<String> dimensions,
                                                    String baselineStart, String currentStart, String timeColumn) {
        SemMetric metric = requirePublished(metricCode);
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("metricCode", metricCode);
        result.put("dimensions", dimensions);
        List<Map<String, Object>> rows = new ArrayList<>();
        if (dimensions != null) {
            for (String dim : dimensions) {
                rows.add(Map.of("dimension", dim, "note", "差分归因占位：请结合 query_metrics 按维分组对比两期"));
            }
        }
        result.put("breakdown", rows);
        result.put("baselineStart", baselineStart);
        result.put("currentStart", currentStart);
        return result;
    }

    private List<Map<String, Object>> decomposeCompose(SemMetric metric, double baseline, double current,
                                                       String timeColumn) {
        List<Map<String, Object>> out = new ArrayList<>();
        try {
            JsonNode node = objectMapper.readTree(metric.getExpressionJson());
            String expr = node.path("expr").asText("");
            Matcher m = METRIC_REF.matcher(expr);
            while (m.find()) {
                String code = m.group(1);
                Double b = scalarValue(requirePublished(code), null, null, timeColumn);
                Double c = b;
                out.add(Map.of("metricCode", code, "delta", c - b, "role", "compose-input"));
            }
        } catch (Exception ignored) {
        }
        out.add(Map.of("metricCode", metric.getCode(), "delta", current - baseline, "role", "total"));
        return out;
    }

    private Double scalarValue(SemMetric metric, String start, String end, String timeColumn) {
        AnalyticsQuery q = new AnalyticsQuery();
        q.setMetricCode(metric.getCode());
        if (StringUtils.hasText(timeColumn)) {
            q.setTimeColumn(timeColumn);
            q.setTimeStart(start);
            q.setTimeEnd(end);
        }
        var exec = analyticsExecutionService.execute(q, false);
        if (!exec.isSuccess()) {
            return 0.0;
        }
        if (exec.getInsight() != null) {
            Object total = exec.getInsight().get("total");
            if (total instanceof Number n) {
                return n.doubleValue();
            }
        }
        if (exec.getChart() != null && exec.getChart().getData() != null && !exec.getChart().getData().isEmpty()) {
            Map<String, Object> row = exec.getChart().getData().getFirst();
            Object val = row.get(metric.getCode());
            if (val == null) {
                val = row.values().stream().filter(v -> v instanceof Number).findFirst().orElse(0);
            }
            if (val instanceof Number n) {
                return n.doubleValue();
            }
        }
        return 0.0;
    }

    private SemMetric requirePublished(String code) {
        SemMetric m = metricMapper.selectOne(new LambdaQueryWrapper<SemMetric>()
                .eq(SemMetric::getProjectId, ProjectContextHolder.requireProjectId())
                .eq(SemMetric::getCode, code)
                .eq(SemMetric::getStatus, "PUBLISHED")
                .last("LIMIT 1"));
        if (m == null) {
            throw new BizException("指标未发布: " + code);
        }
        return m;
    }

    private SemModelRun startRun(String scope, String type) {
        SemModelRun run = new SemModelRun();
        run.setProjectId(ProjectContextHolder.requireProjectId());
        run.setRunType(type);
        run.setScopeRef(scope);
        run.setStatus("RUNNING");
        run.setStartedAt(LocalDateTime.now());
        run.setCreatedAt(LocalDateTime.now());
        modelRunMapper.insert(run);
        return run;
    }

    private void finishRun(SemModelRun run, Map<String, Object> result) {
        try {
            run.setSummaryJson(objectMapper.writeValueAsString(result));
            run.setStatus("OK");
        } catch (Exception ex) {
            run.setStatus("FAIL");
            run.setErrorMsg(ex.getMessage());
        }
        run.setFinishedAt(LocalDateTime.now());
        modelRunMapper.updateById(run);
    }
}