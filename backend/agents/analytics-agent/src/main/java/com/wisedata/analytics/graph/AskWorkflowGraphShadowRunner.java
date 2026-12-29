package com.wisedata.analytics.graph;

import com.wisedata.core.analytics.AnalyticsExecutionService;
import com.wisedata.core.analytics.dto.AnalyticsExecution;
import com.wisedata.core.analytics.dto.AnalyticsQuery;
import com.wisedata.core.analytics.dto.AskRunOptions;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

@Slf4j
@Component
@RequiredArgsConstructor
public class AskWorkflowGraphShadowRunner {

    private final AnalyticsExecutionService analyticsExecutionService;

    public void compareAsync(String question, AnalyticsQuery previous, AskRunOptions options,
                             AnalyticsExecution graphExecution) {
        if (graphExecution == null) {
            return;
        }
        try {
            log.warn("ask-workflow-graph-shadow=true: running legacy ask() in addition to graph (compare only)");
            AnalyticsExecution legacy = analyticsExecutionService.ask(question, previous, options);
            boolean match = legacy.isSuccess() == graphExecution.isSuccess()
                    && legacy.isClarify() == graphExecution.isClarify()
                    && legacy.isMarkVerified() == graphExecution.isMarkVerified();
            if (!match) {
                log.warn("ask graph shadow mismatch success legacy={} graph={} clarify legacy={} graph={}",
                        legacy.isSuccess(), graphExecution.isSuccess(),
                        legacy.isClarify(), graphExecution.isClarify());
            }
        } catch (Exception ex) {
            log.warn("ask graph shadow compare failed: {}", ex.getMessage());
        }
    }
}