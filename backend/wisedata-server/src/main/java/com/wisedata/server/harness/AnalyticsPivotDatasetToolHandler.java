package com.wisedata.server.harness;

import com.wisedata.core.analytics.DatasetProfileService;
import com.wisedata.harness.tool.ToolHandler;
import com.wisedata.harness.tool.ToolInvocation;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class AnalyticsPivotDatasetToolHandler implements ToolHandler {

    private final DatasetProfileService datasetProfileService;

    @Override
    public String toolName() {
        return "analytics.pivotDataset";
    }

    @Override
    public Object invoke(ToolInvocation invocation) {
        Long datasetId = ((Number) invocation.getArgs().get("datasetId")).longValue();
        String dimension = String.valueOf(invocation.getArgs().get("dimensionField"));
        String measure = invocation.getArgs().containsKey("measureField")
                ? String.valueOf(invocation.getArgs().get("measureField")) : null;
        int limit = invocation.getArgs().containsKey("limit")
                ? ((Number) invocation.getArgs().get("limit")).intValue() : 500;
        return datasetProfileService.pivot(datasetId, dimension, measure, limit);
    }
}