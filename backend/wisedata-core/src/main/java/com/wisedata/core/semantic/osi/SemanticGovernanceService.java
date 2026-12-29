package com.wisedata.core.semantic.osi;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.wisedata.common.context.ProjectContextHolder;
import com.wisedata.core.entity.SemMetric;
import com.wisedata.core.mapper.SemMetricMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

@Service
@RequiredArgsConstructor
public class SemanticGovernanceService {

    private final SemMetricMapper metricMapper;

    public List<Map<String, Object>> findDuplicateMetrics() {
        long projectId = ProjectContextHolder.requireProjectId();
        List<SemMetric> metrics = metricMapper.selectList(new LambdaQueryWrapper<SemMetric>()
                .eq(SemMetric::getProjectId, projectId));
        Map<String, List<SemMetric>> buckets = new HashMap<>();
        for (SemMetric m : metrics) {
            String fp = fingerprint(m);
            buckets.computeIfAbsent(fp, k -> new ArrayList<>()).add(m);
        }
        List<Map<String, Object>> dupes = new ArrayList<>();
        for (var e : buckets.entrySet()) {
            if (e.getValue().size() < 2) {
                continue;
            }
            dupes.add(Map.of(
                    "fingerprint", e.getKey(),
                    "metrics", e.getValue().stream().map(SemMetric::getCode).toList()));
        }
        return dupes;
    }

    private static String fingerprint(SemMetric m) {
        String formula = m.getFormula() == null ? "" : m.getFormula().trim().toLowerCase(Locale.ROOT);
        String expr = m.getExpressionJson() == null ? "" : m.getExpressionJson().trim();
        String ds = m.getSourceDatasetId() == null ? "" : m.getSourceDatasetId().toString();
        if (StringUtils.hasText(expr)) {
            return "expr:" + expr + "|ds:" + ds;
        }
        return "formula:" + formula + "|ds:" + ds;
    }
}