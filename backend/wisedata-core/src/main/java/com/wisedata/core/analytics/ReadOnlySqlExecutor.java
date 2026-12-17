package com.wisedata.core.analytics;

import com.wisedata.common.exception.BizException;
import com.wisedata.core.config.AnalyticsProperties;
import com.wisedata.core.config.HarnessProperties;
import com.wisedata.core.datasource.model.QueryResult;
import com.wisedata.core.warehouse.WarehouseDatasetService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.Locale;
import java.util.regex.Pattern;

@Service
@RequiredArgsConstructor
public class ReadOnlySqlExecutor {

    private static final Pattern SELECT_ONLY = Pattern.compile("^\\s*select\\b", Pattern.CASE_INSENSITIVE);

    private final WarehouseDatasetService warehouseDatasetService;
    private final HarnessProperties harnessProperties;
    private final AnalyticsProperties analyticsProperties;

    public QueryResult execute(String sql, Integer limit) {
        if (sql == null || sql.isBlank()) {
            throw new BizException("sql is empty");
        }
        String trimmed = sql.trim();
        if (!SELECT_ONLY.matcher(trimmed).find()) {
            throw new BizException("only SELECT statements are allowed");
        }
        int capped = limit != null ? limit : harnessProperties.getAnalyticsRowLimit();
        capped = Math.min(Math.max(capped, 1), harnessProperties.getAnalyticsRowLimit());
        int timeout = analyticsProperties.getQueryTimeoutSeconds();
        return warehouseDatasetService.warehouse().executeQuery(trimmed, capped, timeout);
    }
}