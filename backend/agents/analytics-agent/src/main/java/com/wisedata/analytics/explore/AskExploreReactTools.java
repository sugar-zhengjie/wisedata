package com.wisedata.analytics.explore;

import com.wisedata.core.analytics.DatasetProfileService;
import com.wisedata.core.analytics.SemanticSqlService;
import com.wisedata.core.config.HarnessProperties;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.Map;

/**
 * 探索 ReAct 只读工具（禁止 ETL/建仓）。
 */
@Component
@RequiredArgsConstructor
public class AskExploreReactTools {

    private final DatasetProfileService datasetProfileService;
    private final SemanticSqlService semanticSqlService;
    private final HarnessProperties harnessProperties;

    public Map<String, Object> describeDataset(long datasetId, int limit) {
        int capped = Math.min(limit > 0 ? limit : 200, harnessProperties.getAnalyticsRowLimit() * 2);
        return datasetProfileService.describe(datasetId, capped);
    }

    public Map<String, Object> semanticSqlReadOnly(String question) {
        int limit = Math.max(1, harnessProperties.getAnalyticsRowLimit());
        return semanticSqlService.translateAndRun(question, limit);
    }
}