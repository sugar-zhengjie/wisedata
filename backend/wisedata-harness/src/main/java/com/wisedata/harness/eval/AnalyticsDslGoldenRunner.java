package com.wisedata.harness.eval;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.wisedata.core.analytics.AnalyticsExecutionService;
import com.wisedata.core.analytics.SemanticQueryCompiler;
import com.wisedata.core.analytics.dto.AnalyticsExecution;
import com.wisedata.core.analytics.dto.AnalyticsQuery;
import com.wisedata.core.analytics.dto.CompileOutcome;
import com.wisedata.harness.persistence.HarnessEvalGolden;
import com.wisedata.harness.persistence.HarnessEvalGoldenMapper;
import com.wisedata.harness.persistence.HarnessEvalGoldenRun;
import com.wisedata.harness.persistence.HarnessEvalGoldenRunMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;

@Slf4j
@Service
@RequiredArgsConstructor
public class AnalyticsDslGoldenRunner {

    private final HarnessEvalGoldenMapper goldenMapper;
    private final HarnessEvalGoldenRunMapper goldenRunMapper;
    private final AnalyticsExecutionService analyticsExecutionService;
    private final SemanticQueryCompiler semanticQueryCompiler;
    private final ObjectMapper objectMapper;

    public Map<String, Object> run() {
        List<HarnessEvalGolden> cases = goldenMapper.selectList(new LambdaQueryWrapper<HarnessEvalGolden>()
                .eq(HarnessEvalGolden::getProjectId, com.wisedata.common.context.ProjectContextHolder.requireProjectId())
                .eq(HarnessEvalGolden::getEnabled, true)
                .eq(HarnessEvalGolden::getAgentType, "ANALYTICS")
                .in(HarnessEvalGolden::getEvalMode, "DSL", "DSL_SQL"));
        List<Map<String, Object>> results = new ArrayList<>();
        int passed = 0;
        for (HarnessEvalGolden g : cases) {
            boolean ok = true;
            String detail = "";
            try {
                AnalyticsExecution planned = analyticsExecutionService.plan(g.getUserPrompt(), null);
                if (planned.isClarify() || planned.getQuery() == null) {
                    ok = false;
                    detail = "clarify: " + planned.getMessage();
                } else {
                    Map<String, Object> expected = objectMapper.readValue(
                            g.getExpectedDslJson(), new TypeReference<>() {});
                    ok = dslMatches(expected, planned.getQuery());
                    if (ok && "DSL_SQL".equalsIgnoreCase(g.getEvalMode())) {
                        CompileOutcome compiled = semanticQueryCompiler.compile(planned.getQuery(), true);
                        if (!compiled.isOk()) {
                            ok = false;
                            detail = compiled.getMessage();
                        } else if (g.getExpectedSqlContains() != null
                                && !compiled.getSql().toUpperCase(Locale.ROOT)
                                .contains(g.getExpectedSqlContains().toUpperCase(Locale.ROOT))) {
                            ok = false;
                            detail = "SQL missing fragment: " + g.getExpectedSqlContains();
                        }
                    }
                }
            } catch (Exception ex) {
                ok = false;
                detail = ex.getMessage();
                log.debug("DSL golden {} failed: {}", g.getCaseCode(), ex.getMessage());
            }
            if (ok) {
                passed++;
            }
            HarnessEvalGoldenRun run = new HarnessEvalGoldenRun();
            run.setGoldenId(g.getId());
            run.setActualReply(detail.isEmpty() ? "dsl-ok" : detail);
            run.setSimilarity(ok ? 1.0 : 0.0);
            run.setPassed(ok);
            run.setRanAt(LocalDateTime.now());
            goldenRunMapper.insert(run);
            results.add(Map.of(
                    "caseCode", g.getCaseCode(),
                    "evalMode", g.getEvalMode() == null ? "DSL" : g.getEvalMode(),
                    "passed", ok,
                    "detail", detail));
        }
        Map<String, Object> summary = new LinkedHashMap<>();
        summary.put("total", cases.size());
        summary.put("passed", passed);
        summary.put("passRate", cases.isEmpty() ? 1.0 : (double) passed / cases.size());
        summary.put("results", results);
        return summary;
    }

    private boolean dslMatches(Map<String, Object> expected, AnalyticsQuery actual) {
        if (expected == null || actual == null) {
            return false;
        }
        if (expected.containsKey("metricCode")) {
            if (!Objects.equals(String.valueOf(expected.get("metricCode")), actual.getMetricCode())) {
                return false;
            }
        }
        if (expected.containsKey("comparison")) {
            if (!Objects.equals(String.valueOf(expected.get("comparison")), actual.getComparison())) {
                return false;
            }
        }
        if (expected.get("dimensions") instanceof List<?> expDims) {
            List<String> act = actual.getDimensions() == null ? List.of() : actual.getDimensions();
            if (expDims.size() != act.size()) {
                return false;
            }
            for (int i = 0; i < expDims.size(); i++) {
                if (!Objects.equals(String.valueOf(expDims.get(i)), act.get(i))) {
                    return false;
                }
            }
        }
        return true;
    }
}