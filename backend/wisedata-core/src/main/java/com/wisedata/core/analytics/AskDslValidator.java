package com.wisedata.core.analytics;

import com.wisedata.common.context.ProjectContextHolder;
import com.wisedata.core.analytics.dto.AnalyticsQuery;
import com.wisedata.core.analytics.dto.CompileOutcome;
import com.wisedata.core.dataset.DatasetService;
import com.wisedata.core.entity.DsDataset;
import com.wisedata.core.entity.DsDatasetColumn;
import com.wisedata.core.semantic.SemanticService;
import lombok.RequiredArgsConstructor;
import lombok.Value;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

@Service
@RequiredArgsConstructor
public class AskDslValidator {

    private final DatasetService datasetService;
    private final SemanticService semanticService;
    private final SemanticQueryCompiler semanticQueryCompiler;

    public ValidationResult validate(AnalyticsQuery query) {
        if (query == null) {
            return ValidationResult.fail("缺少 AnalyticsQuery DSL");
        }
        if (query.getDatasetId() != null) {
            DsDataset ds = datasetService.getById(query.getDatasetId());
            long projectId = ProjectContextHolder.requireProjectId();
            if (ds.getProjectId() != null && ds.getProjectId() != projectId) {
                return ValidationResult.fail("数据集不属于当前项目");
            }
        }
        if (StringUtils.hasText(query.getMetricCode()) && !query.isExploreQuery()) {
            boolean published = semanticService.listPublishedMetrics().stream()
                    .anyMatch(m -> query.getMetricCode().equalsIgnoreCase(m.getCode()));
            if (!published) {
                return ValidationResult.fail("指标未发布或不存在: " + query.getMetricCode());
            }
        }
        if (query.getDatasetId() != null) {
            Set<String> allowed = columnWhitelist(query.getDatasetId());
            for (String dim : query.getDimensions()) {
                if (dim != null && !allowed.contains(dim.toLowerCase(Locale.ROOT))) {
                    return ValidationResult.fail("维度列不在白名单: " + dim);
                }
            }
            if (query.getFilters() != null) {
                for (var f : query.getFilters()) {
                    if (f.getColumn() != null && !allowed.contains(f.getColumn().toLowerCase(Locale.ROOT))) {
                        return ValidationResult.fail("过滤列不在白名单: " + f.getColumn());
                    }
                }
            }
        }
        if (StringUtils.hasText(query.getExploreSqlOverride())) {
            try {
                AnalyticsSqlCompiler.assertExploreOverrideSql(query.getExploreSqlOverride());
            } catch (RuntimeException e) {
                return ValidationResult.fail(e.getMessage());
            }
        }
        if (query.isExploreQuery()) {
            boolean hasMeasures = query.getAdHocMeasures() != null && !query.getAdHocMeasures().isEmpty();
            boolean hasSql = StringUtils.hasText(query.getExploreSqlOverride());
            if (!hasMeasures && !hasSql && !StringUtils.hasText(query.getMetricCode())) {
                return ValidationResult.fail("探索问数缺少 adHocMeasures 或 exploreSqlOverride");
            }
        }
        CompileOutcome dry = semanticQueryCompiler.compile(query, true);
        if (!dry.isOk()) {
            return ValidationResult.fail(dry.getMessage() == null ? "DSL 编译失败" : dry.getMessage());
        }
        return ValidationResult.ok(dry.getSql());
    }

    private Set<String> columnWhitelist(Long datasetId) {
        Set<String> allowed = new HashSet<>();
        List<DsDatasetColumn> cols = datasetService.listColumnsForAnalytics(datasetId);
        for (DsDatasetColumn c : cols) {
            if (c.getColumnName() != null) {
                allowed.add(c.getColumnName().toLowerCase(Locale.ROOT));
            }
        }
        return allowed;
    }

    @Value
    public static class ValidationResult {
        boolean valid;
        String sqlPreview;
        String errorMessage;

        public static ValidationResult ok(String sql) {
            return new ValidationResult(true, sql, null);
        }

        public static ValidationResult fail(String msg) {
            return new ValidationResult(false, null, msg);
        }
    }
}