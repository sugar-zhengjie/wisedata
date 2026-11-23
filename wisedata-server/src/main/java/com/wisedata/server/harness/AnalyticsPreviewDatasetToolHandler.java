package com.wisedata.server.harness;

import com.wisedata.core.analytics.AnalyticsQueryService;
import com.wisedata.harness.tool.ToolHandler;
import com.wisedata.harness.tool.ToolInvocation;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class AnalyticsPreviewDatasetToolHandler implements ToolHandler {

    private final AnalyticsQueryService analyticsQueryService;

    @Override
    public String toolName() {
        return "analytics.executeReadOnlyQuery";
    }

    @Override
    public Object invoke(ToolInvocation invocation) {
        Long datasetId = ((Number) invocation.getArgs().get("datasetId")).longValue();
        int limit = invocation.getArgs().containsKey("limit")
                ? ((Number) invocation.getArgs().get("limit")).intValue() : 100;
        return analyticsQueryService.previewDataset(datasetId, limit);
    }
}