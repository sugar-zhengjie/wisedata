package com.wisedata.core.semantic.osi;

import com.wisedata.core.analytics.SemanticQueryCompiler;
import com.wisedata.core.analytics.dto.AnalyticsQuery;
import com.wisedata.core.analytics.dto.CompileOutcome;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Service
@RequiredArgsConstructor
public class SemanticMetricQueryService {

    private final SemanticQueryCompiler semanticQueryCompiler;
    private final SemanticModelCompiler semanticModelCompiler;
    private final SemanticModelAssembler semanticModelAssembler;

    public Map<String, Object> query(List<String> metricCodes, AnalyticsQuery template, boolean dryRun) {
        AnalyticsQuery query = template != null ? template.copy() : new AnalyticsQuery();
        if (metricCodes != null && !metricCodes.isEmpty()) {
            query.setMetricCode(metricCodes.getFirst());
        }
        CompileOutcome outcome = semanticQueryCompiler.compile(query, true);
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("dryRun", dryRun);
        result.put("metricCodes", metricCodes);
        result.put("materialization", semanticModelCompiler.useDefinedMaterialization(query) ? "DEFINED" : "TABLE");
        if (outcome.isOk()) {
            result.put("sql", outcome.getSql());
            result.put("compareSql", outcome.getCompareSql());
        } else {
            result.put("error", outcome.getMessage());
        }
        if (query.getMetricCode() != null) {
            result.put("logic", semanticModelAssembler.metricLogicBundle(query.getMetricCode()));
        }
        return result;
    }
}