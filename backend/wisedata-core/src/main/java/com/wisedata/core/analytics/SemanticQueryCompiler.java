package com.wisedata.core.analytics;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.wisedata.common.context.ProjectContextHolder;
import com.wisedata.common.enums.SemanticStatus;
import com.wisedata.core.analytics.dto.AnalyticsFilter;
import com.wisedata.core.analytics.dto.AnalyticsQuery;
import com.wisedata.core.analytics.dto.CompileOutcome;
import com.wisedata.core.dataset.DatasetService;
import com.wisedata.core.datasource.JdbcDataSourceConnector;
import com.wisedata.core.entity.DsDataset;
import com.wisedata.core.entity.DsDatasetColumn;
import com.wisedata.core.entity.SemBinding;
import com.wisedata.core.entity.SemMetric;
import com.wisedata.core.mapper.SemBindingMapper;
import com.wisedata.core.mapper.SemMetricMapper;
import com.wisedata.core.semantic.DerivedMetricResolver;
import com.wisedata.core.semantic.osi.SemanticModelCompiler;
import com.wisedata.core.warehouse.WarehouseDatasetService;
import com.wisedata.common.exception.BizException;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

@Service
@RequiredArgsConstructor
public class SemanticQueryCompiler {

    private final SemMetricMapper metricMapper;
    private final SemBindingMapper bindingMapper;
    private final DatasetService datasetService;
    private final WarehouseDatasetService warehouseDatasetService;
    private final RowPolicyService rowPolicyService;
    private final MandatoryFilterService mandatoryFilterService;
    private final DerivedMetricResolver derivedMetricResolver;
    private final ExploreSqlPhysicalRewriter exploreSqlPhysicalRewriter;
    private final SemanticModelCompiler semanticModelCompiler;

    public Long datasetIdForMetric(String metricCode) {
        SemMetric metric = findMetric(null, metricCode);
        if (metric == null) {
            return null;
        }
        SemBinding binding = findBinding(metric.getId());
        return binding == null ? metric.getSourceDatasetId() : binding.getDatasetId();
    }

    public CompileOutcome compile(AnalyticsQuery query, boolean enforceRls) {
        if (query != null && query.isExploreQuery()) {
            return compileExplore(query, enforceRls);
        }
        return compileInternal(query, enforceRls, false);
    }

    public CompileOutcome compileExplore(AnalyticsQuery query, boolean enforceRls) {
        if (query == null || !query.isExploreQuery()
                || query.getAdHocMeasures() == null || query.getAdHocMeasures().isEmpty()) {
            return CompileOutcome.fail("探索问数缺少聚合口径");
        }
        if (query.getDatasetId() == null) {
            return CompileOutcome.fail("探索问数未指定数据集");
        }
        if (org.springframework.util.StringUtils.hasText(query.getExploreSqlOverride())) {
            return compileExploreSqlOverride(query, enforceRls);
        }
        long projectId = ProjectContextHolder.requireProjectId();
        DsDataset dataset = datasetService.getById(query.getDatasetId());
        if (dataset == null) {
            return CompileOutcome.fail("数据集不存在");
        }
        if (dataset.getProjectId() != null && !dataset.getProjectId().equals(projectId)) {
            return CompileOutcome.failCrossProject(AnalyticsBoundaryGuard.COMPILE_CROSS_PROJECT);
        }
        List<DsDatasetColumn> columns = datasetService.listColumnsForAnalytics(query.getDatasetId());
        Set<String> names = columnNames(columns);
        if (names.isEmpty()) {
            return CompileOutcome.fail("数据集没有列定义（含数仓探测）");
        }
        if (query.getDimensions() == null) {
            query.setDimensions(new ArrayList<>());
        }
        if (query.getFilters() == null) {
            query.setFilters(new ArrayList<>());
        }
        for (String dim : query.getDimensions()) {
            if (!names.contains(dim)) {
                return CompileOutcome.fail("字段不存在: " + dim);
            }
        }
        for (AnalyticsFilter filter : query.getFilters()) {
            if (filter.getColumn() == null || !names.contains(filter.getColumn())) {
                return CompileOutcome.fail("筛选字段不存在: " + (filter.getColumn() == null ? "" : filter.getColumn()));
            }
        }
        try {
            var warehouse = warehouseDatasetService.warehouse();
            String dialect = warehouse.getDialect();
            String tableRef = JdbcDataSourceConnector.quoteStatic(datasetService.resolveWarehouseTable(dataset), dialect);
            AnalyticsQuery sqlQuery = query.copy();
            List<AnalyticsFilter> mandatory = mandatoryFilterService.filtersFor(query.getDatasetId());
            List<AnalyticsFilter> policies = rowPolicyService.filtersFor(query.getDatasetId(), enforceRls);
            for (AnalyticsFilter filter : mandatory) {
                if (!names.contains(filter.getColumn())) {
                    return CompileOutcome.fail("必加过滤字段不存在: " + filter.getColumn());
                }
            }
            for (AnalyticsFilter policy : policies) {
                if (!names.contains(policy.getColumn())) {
                    return CompileOutcome.fail("行级策略字段不存在: " + policy.getColumn());
                }
            }
            sqlQuery.setFilters(mergeFilters(query.getFilters(), mandatory, policies));
            AnalyticsSqlCompiler.CompiledSql compiled = AnalyticsSqlCompiler.compileExplore(dialect, tableRef, sqlQuery);
            CompileOutcome outcome = CompileOutcome.success(query, compiled.sql(), null);
            outcome.setRowPoliciesApplied(!policies.isEmpty());
            outcome.setMandatoryFilterApplied(!mandatory.isEmpty());
            return outcome;
        } catch (BizException ex) {
            return CompileOutcome.fail(ex.getMessage());
        }
    }

    private CompileOutcome compileExploreSqlOverride(AnalyticsQuery query, boolean enforceRls) {
        long projectId = ProjectContextHolder.requireProjectId();
        DsDataset dataset = datasetService.getById(query.getDatasetId());
        if (dataset == null) {
            return CompileOutcome.fail("数据集不存在");
        }
        if (dataset.getProjectId() != null && !dataset.getProjectId().equals(projectId)) {
            return CompileOutcome.failCrossProject(AnalyticsBoundaryGuard.COMPILE_CROSS_PROJECT);
        }
        try {
            String sql = AnalyticsSqlCompiler.assertExploreOverrideSql(query.getExploreSqlOverride());
            String warehouseTable = datasetService.resolveWarehouseTable(dataset);
            sql = ExploreSqlPrimaryTableBinder.bindPrimaryTable(sql, warehouseTable);
            sql = exploreSqlPhysicalRewriter.rewrite(sql, query.getDatasetId());
            CompileOutcome outcome = CompileOutcome.success(query, sql, null);
            outcome.setMandatoryFilterApplied(false);
            outcome.setRowPoliciesApplied(false);
            return outcome;
        } catch (BizException ex) {
            return CompileOutcome.fail(ex.getMessage());
        }
    }

    /**
     * 治理审批预览：允许草稿/审批中指标参与编译，便于审核人查看 SQL 口径。
     */
    public CompileOutcome compileForGovernanceReview(AnalyticsQuery query, boolean enforceRls) {
        return compileInternal(query, enforceRls, true);
    }

    private CompileOutcome compileInternal(AnalyticsQuery query, boolean enforceRls, boolean governanceReview) {
        if (query == null || (query.getMetricCode() == null && query.getMetricId() == null)) {
            return CompileOutcome.fail("未指定指标");
        }
        SemMetric surface = governanceReview
                ? findMetricIncludingPending(query.getMetricId(), query.getMetricCode())
                : findMetric(query.getMetricId(), query.getMetricCode());
        if (surface == null) {
            return CompileOutcome.fail(governanceReview ? "未找到指标" : "未找到已发布指标");
        }
        DerivedMetricResolver.ResolvedMetric resolved = derivedMetricResolver.resolve(surface);
        SemMetric metric = resolved.physicalMetric();
        derivedMetricResolver.applyToQuery(surface, resolved, query);
        SemBinding binding = findBinding(metric.getId());
        Long bindingDs = binding != null ? binding.getDatasetId() : null;
        Long datasetId = semanticModelCompiler.resolveDatasetId(surface, metric, bindingDs);
        if (datasetId == null) {
            datasetId = metric.getSourceDatasetId();
        }
        if (datasetId == null) {
            return CompileOutcome.fail("指标没有绑定数据集");
        }
        long projectId = ProjectContextHolder.requireProjectId();
        if (surface.getProjectId() != null && !surface.getProjectId().equals(projectId)) {
            return CompileOutcome.failCrossProject(AnalyticsBoundaryGuard.COMPILE_CROSS_PROJECT);
        }
        DsDataset dataset = datasetService.getById(datasetId);
        if (dataset == null) {
            return CompileOutcome.fail("数据集不存在");
        }
        if (dataset.getProjectId() != null && !dataset.getProjectId().equals(projectId)) {
            return CompileOutcome.failCrossProject(AnalyticsBoundaryGuard.COMPILE_CROSS_PROJECT);
        }
        List<DsDatasetColumn> columns = datasetService.listColumns(datasetId);
        Set<String> names = new HashSet<>();
        for (DsDatasetColumn column : columns) {
            if (column.getColumnName() != null) {
                names.add(column.getColumnName());
            }
        }
        if (names.isEmpty()) {
            return CompileOutcome.fail("数据集没有列定义");
        }
        query.setMetricId(surface.getId());
        query.setMetricCode(surface.getCode());
        query.setMetricName(surface.getName());
        query.setDatasetId(datasetId);
        if (query.getDimensions() == null) {
            query.setDimensions(new ArrayList<>());
        }
        if (query.getFilters() == null) {
            query.setFilters(new ArrayList<>());
        }
        if (query.getTimeGrain() != null && query.getTimeColumn() != null
                && !query.getDimensions().contains(query.getTimeColumn())) {
            List<String> dims = new ArrayList<>();
            dims.add(query.getTimeColumn());
            dims.addAll(query.getDimensions());
            query.setDimensions(dims);
        }
        if (query.getLimit() == null) {
            query.setLimit(200);
        }
        for (String dim : query.getDimensions()) {
            if (!names.contains(dim)) {
                return CompileOutcome.fail("字段不存在: " + dim);
            }
        }
        if (query.getTimeColumn() != null && !names.contains(query.getTimeColumn())) {
            return CompileOutcome.fail("时间字段不存在: " + query.getTimeColumn());
        }
        for (AnalyticsFilter filter : query.getFilters()) {
            if (filter.getColumn() == null || !names.contains(filter.getColumn())) {
                return CompileOutcome.fail("筛选字段不存在: " + (filter.getColumn() == null ? "" : filter.getColumn()));
            }
        }
        String column = binding != null && binding.getColumnName() != null ? binding.getColumnName() : metric.getCode();
        if (!names.contains(column) && (metric.getFormula() == null || metric.getFormula().isBlank())) {
            return CompileOutcome.fail("指标字段不存在: " + column);
        }
        try {
            var warehouse = warehouseDatasetService.warehouse();
            String dialect = warehouse.getDialect();
            String tableRef = JdbcDataSourceConnector.quoteStatic(datasetService.resolveWarehouseTable(dataset), dialect);
            String formula = semanticModelCompiler.resolveFormula(surface, metric, column, dialect);
            if (formula == null || formula.isBlank()) {
                formula = metric.getFormula() != null && !metric.getFormula().isBlank()
                        ? metric.getFormula()
                        : "SUM(" + AnalyticsSqlCompiler.quote(dialect, column) + ")";
            }
            AnalyticsQuery sqlQuery = query.copy();
            List<AnalyticsFilter> mandatory = mandatoryFilterService.filtersFor(datasetId);
            for (AnalyticsFilter filter : mandatory) {
                if (!names.contains(filter.getColumn())) {
                    return CompileOutcome.fail("必加过滤字段不存在: " + filter.getColumn());
                }
            }
            List<AnalyticsFilter> policies = rowPolicyService.filtersFor(datasetId, enforceRls);
            for (AnalyticsFilter policy : policies) {
                if (!names.contains(policy.getColumn())) {
                    return CompileOutcome.fail("行级策略字段不存在: " + policy.getColumn());
                }
            }
            sqlQuery.setFilters(mergeFilters(query.getFilters(), mandatory, policies));
            AnalyticsSqlCompiler.CompiledSql compiled = AnalyticsSqlCompiler.compile(
                    dialect, tableRef, formula, query.getMetricCode(), sqlQuery);
            CompileOutcome outcome = CompileOutcome.success(query, compiled.sql(), compiled.compareSql());
            outcome.setRowPoliciesApplied(!policies.isEmpty());
            outcome.setMandatoryFilterApplied(!mandatory.isEmpty());
            return outcome;
        } catch (BizException ex) {
            return CompileOutcome.fail(ex.getMessage());
        }
    }

    private SemMetric findMetricIncludingPending(Long metricId, String metricCode) {
        long projectId = ProjectContextHolder.requireProjectId();
        if (metricId != null) {
            SemMetric metric = metricMapper.selectById(metricId);
            if (metric != null && metric.getProjectId() != null && metric.getProjectId().equals(projectId)) {
                return metric;
            }
        }
        if (metricCode == null || metricCode.isBlank()) {
            return null;
        }
        return metricMapper.selectOne(new LambdaQueryWrapper<SemMetric>()
                .eq(SemMetric::getProjectId, projectId)
                .eq(SemMetric::getCode, metricCode)
                .last("LIMIT 1"));
    }

    private SemMetric findMetric(Long metricId, String metricCode) {
        if (metricId != null) {
            SemMetric metric = metricMapper.selectById(metricId);
            if (metric != null && SemanticStatus.PUBLISHED.name().equals(metric.getStatus())) {
                return metric;
            }
        }
        if (metricCode == null || metricCode.isBlank()) {
            return null;
        }
        return metricMapper.selectOne(new LambdaQueryWrapper<SemMetric>()
                .eq(SemMetric::getProjectId, ProjectContextHolder.requireProjectId())
                .eq(SemMetric::getStatus, SemanticStatus.PUBLISHED.name())
                .eq(SemMetric::getCode, metricCode)
                .last("LIMIT 1"));
    }

    private SemBinding findBinding(Long metricId) {
        SemBinding binding = bindingMapper.selectOne(new LambdaQueryWrapper<SemBinding>()
                .eq(SemBinding::getLogicalType, "METRIC")
                .eq(SemBinding::getLogicalId, metricId)
                .eq(SemBinding::getStatus, SemanticStatus.PUBLISHED.name())
                .last("LIMIT 1"));
        if (binding != null) {
            return binding;
        }
        return bindingMapper.selectOne(new LambdaQueryWrapper<SemBinding>()
                .eq(SemBinding::getLogicalType, "METRIC")
                .eq(SemBinding::getLogicalId, metricId)
                .last("LIMIT 1"));
    }

    private static List<AnalyticsFilter> mergeFilters(List<AnalyticsFilter> user,
                                                     List<AnalyticsFilter> mandatory,
                                                     List<AnalyticsFilter> policies) {
        List<AnalyticsFilter> merged = new ArrayList<>();
        merged.addAll(mandatory);
        java.util.Set<String> mandatoryColumns = new java.util.HashSet<>();
        for (AnalyticsFilter filter : mandatory) {
            mandatoryColumns.add(filter.getColumn());
        }
        if (user != null) {
            for (AnalyticsFilter filter : user) {
                if (filter.getColumn() != null && !mandatoryColumns.contains(filter.getColumn())) {
                    merged.add(filter);
                }
            }
        }
        merged.addAll(policies);
        return merged;
    }

    private static Set<String> columnNames(List<DsDatasetColumn> columns) {
        Set<String> names = new HashSet<>();
        if (columns == null) {
            return names;
        }
        for (DsDatasetColumn column : columns) {
            if (column.getColumnName() != null) {
                names.add(column.getColumnName());
            }
        }
        return names;
    }
}
