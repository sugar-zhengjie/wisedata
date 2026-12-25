package com.wisedata.core.analytics;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.wisedata.common.context.ProjectContextHolder;
import com.wisedata.common.enums.MetricType;
import com.wisedata.common.enums.SemanticStatus;
import com.wisedata.common.exception.BizException;
import com.wisedata.core.analytics.dto.AnalyticsFilter;
import com.wisedata.core.analytics.dto.ExplorePlan;
import com.wisedata.core.config.AnalyticsProperties;
import com.wisedata.core.entity.SemBinding;
import com.wisedata.core.entity.SemDimension;
import com.wisedata.core.entity.SemMetric;
import com.wisedata.core.mapper.SemBindingMapper;
import com.wisedata.core.mapper.SemDimensionMapper;
import com.wisedata.core.mapper.SemMetricMapper;
import com.wisedata.core.semantic.SemanticService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.util.ArrayList;
import java.util.List;

/**
 * 问数推断出口径后：已发布/草稿则复用并补绑定，否则为用户自动登记语义草稿（不强制走审批发布）。
 */
@Service
@RequiredArgsConstructor
public class AskSemanticCatalogMaintainer {

    public static final String ORIGIN_ASK = "ASK_AUTO";

    private final AnalyticsProperties analyticsProperties;
    private final SemanticService semanticService;
    private final SemDimensionMapper dimensionMapper;
    private final SemMetricMapper metricMapper;
    private final SemBindingMapper bindingMapper;
    private final ObjectMapper objectMapper;

    @Transactional
    public MaintenanceReport maintain(ExplorePlan.CatalogSeed seed) {
        if (!analyticsProperties.isAutoMaintainSemanticFromAsk() || seed == null || seed.datasetId() == null) {
            return MaintenanceReport.empty();
        }
        long projectId = ProjectContextHolder.requireProjectId();
        List<String> reusedDims = new ArrayList<>();
        List<String> createdDims = new ArrayList<>();
        List<String> reusedMetrics = new ArrayList<>();
        List<String> createdMetrics = new ArrayList<>();

        for (ExplorePlan.DimSeed dim : seed.dimensions()) {
            SemDimension existing = findDimension(projectId, dim.label(), dim.columnName());
            if (existing != null) {
                ensureDimensionBinding(existing.getId(), seed.datasetId(), dim.columnName());
                reusedDims.add(label(existing.getName(), existing.getCode()));
            } else {
                SemDimension d = new SemDimension();
                d.setCode(uniqueDimensionCode(projectId, dim.columnName()));
                d.setName(dim.label());
                d.setSourceDatasetId(seed.datasetId());
                d.setOrigin(ORIGIN_ASK);
                d.setConfidence(0.75);
                d.setDescription(truncate("[问数自动登记] " + excerpt(seed.question())));
                d = semanticService.saveDimensionDraft(d);
                ensureDimensionBinding(d.getId(), seed.datasetId(), dim.columnName());
                createdDims.add(label(d.getName(), d.getCode()));
            }
        }

        for (ExplorePlan.MeasureSeed measure : seed.measures()) {
            SemMetric existing = findMetric(projectId, seed.datasetId(), measure.spec());
            if (existing != null) {
                ensureMetricBinding(existing.getId(), seed.datasetId(), measure.bindingColumn());
                reusedMetrics.add(label(existing.getName(), existing.getCode()));
            } else {
                SemMetric m = new SemMetric();
                m.setCode(uniqueMetricCode(projectId, measure.spec().key()));
                m.setName(measure.spec().label());
                m.setSourceDatasetId(seed.datasetId());
                m.setOrigin(ORIGIN_ASK);
                m.setMetricType(MetricType.ATOMIC.name());
                m.setFormula(measure.sqlExpr());
                m.setAggFn(aggFn(measure.spec().kind()));
                m.setModifierJson(filtersJson(seed.filters()));
                m.setConfidence(0.75);
                m.setDescription(truncate("[问数自动登记] " + excerpt(seed.question())));
                m = semanticService.saveMetricDraft(m);
                ensureMetricBinding(m.getId(), seed.datasetId(), measure.bindingColumn());
                createdMetrics.add(label(m.getName(), m.getCode()));
            }
        }

        return new MaintenanceReport(reusedDims, createdDims, reusedMetrics, createdMetrics);
    }

    public static String formatUserHint(MaintenanceReport report) {
        if (report == null || report.isEmpty()) {
            return "";
        }
        StringBuilder sb = new StringBuilder();
        sb.append("语义层：");
        if (!report.reusedDimensions().isEmpty()) {
            sb.append("复用维度 ").append(String.join("、", report.reusedDimensions()));
        }
        if (!report.createdDimensions().isEmpty()) {
            if (!report.reusedDimensions().isEmpty()) {
                sb.append("；");
            }
            sb.append("新建维度草稿 ").append(String.join("、", report.createdDimensions()));
        }
        if (!report.reusedMetrics().isEmpty()) {
            if (!report.reusedDimensions().isEmpty() || !report.createdDimensions().isEmpty()) {
                sb.append("；");
            }
            sb.append("复用指标 ").append(String.join("、", report.reusedMetrics()));
        }
        if (!report.createdMetrics().isEmpty()) {
            if (!report.reusedMetrics().isEmpty() || !report.reusedDimensions().isEmpty()
                    || !report.createdDimensions().isEmpty()) {
                sb.append("；");
            }
            sb.append("新建指标草稿 ").append(String.join("、", report.createdMetrics()));
        }
        sb.append("（可在「语义」中核对后发布）。");
        return sb.toString();
    }

    /** 轻量问数：仅对话内展示推断口径，不写语义层表。 */
    public static String formatEphemeralCatalogHint(ExplorePlan.CatalogSeed seed) {
        if (seed == null) {
            return "";
        }
        StringBuilder sb = new StringBuilder();
        sb.append("本会话口径（未写入数仓语义层）：");
        if (seed.dimensions() != null && !seed.dimensions().isEmpty()) {
            sb.append("\n- 维度：");
            seed.dimensions().forEach(d -> sb.append(d.label()).append("→").append(d.columnName()).append(" "));
        }
        if (seed.measures() != null && !seed.measures().isEmpty()) {
            sb.append("\n- 指标：");
            seed.measures().forEach(m -> sb.append(m.spec().label()).append(" "));
        }
        if ((seed.dimensions() == null || seed.dimensions().isEmpty())
                && (seed.measures() == null || seed.measures().isEmpty())) {
            sb.append("已按探索问数执行 SQL；关闭「自动创建数仓」时不登记维度/指标草稿。");
        }
        return sb.toString().trim();
    }

    private SemDimension findDimension(long projectId, String label, String column) {
        SemDimension byCode = dimensionMapper.selectOne(new LambdaQueryWrapper<SemDimension>()
                .eq(SemDimension::getProjectId, projectId)
                .eq(SemDimension::getCode, column)
                .orderByDesc(SemDimension::getId)
                .last("LIMIT 1"));
        if (byCode != null) {
            return byCode;
        }
        if (StringUtils.hasText(label)) {
            return dimensionMapper.selectOne(new LambdaQueryWrapper<SemDimension>()
                    .eq(SemDimension::getProjectId, projectId)
                    .eq(SemDimension::getName, label)
                    .orderByDesc(SemDimension::getId)
                    .last("LIMIT 1"));
        }
        return null;
    }

    private SemMetric findMetric(long projectId, Long datasetId, NaturalLanguageAskParser.ParsedMeasure spec) {
        SemMetric byCode = metricMapper.selectOne(new LambdaQueryWrapper<SemMetric>()
                .eq(SemMetric::getProjectId, projectId)
                .eq(SemMetric::getCode, spec.key())
                .orderByDesc(SemMetric::getId)
                .last("LIMIT 1"));
        if (byCode != null) {
            return byCode;
        }
        SemMetric byName = metricMapper.selectOne(new LambdaQueryWrapper<SemMetric>()
                .eq(SemMetric::getProjectId, projectId)
                .eq(SemMetric::getName, spec.label())
                .orderByDesc(SemMetric::getId)
                .last("LIMIT 1"));
        if (byName != null) {
            return byName;
        }
        return PublishedMeasureMatcher.match(spec, semanticService.listPublishedMetrics(), datasetId, bindingMapper)
                .orElse(null);
    }

    private void ensureDimensionBinding(Long dimensionId, Long datasetId, String column) {
        if (!bindingExists("DIMENSION", dimensionId, datasetId, column)) {
            SemBinding b = new SemBinding();
            b.setLogicalType("DIMENSION");
            b.setLogicalId(dimensionId);
            b.setDatasetId(datasetId);
            b.setColumnName(column);
            b.setStatus(SemanticStatus.DRAFT.name());
            b.setOrigin(ORIGIN_ASK);
            b.setConfidence(0.75);
            b.setVersionNo(0);
            semanticService.saveBinding(b);
        }
    }

    private void ensureMetricBinding(Long metricId, Long datasetId, String column) {
        if (!StringUtils.hasText(column)) {
            return;
        }
        if (!bindingExists("METRIC", metricId, datasetId, column)) {
            SemBinding b = new SemBinding();
            b.setLogicalType("METRIC");
            b.setLogicalId(metricId);
            b.setDatasetId(datasetId);
            b.setColumnName(column);
            b.setStatus(SemanticStatus.DRAFT.name());
            b.setOrigin(ORIGIN_ASK);
            b.setConfidence(0.75);
            b.setVersionNo(0);
            semanticService.saveBinding(b);
        }
    }

    private boolean bindingExists(String logicalType, Long logicalId, Long datasetId, String column) {
        Long count = bindingMapper.selectCount(new LambdaQueryWrapper<SemBinding>()
                .eq(SemBinding::getLogicalType, logicalType)
                .eq(SemBinding::getLogicalId, logicalId)
                .eq(SemBinding::getDatasetId, datasetId)
                .eq(SemBinding::getColumnName, column));
        return count != null && count > 0;
    }

    private static String aggFn(NaturalLanguageAskParser.MeasureKind kind) {
        return switch (kind) {
            case COUNT_DISTINCT_SUBJECT -> "COUNT";
            case AVG_AGE, AVG_BMI -> "AVG";
            case BIOMARKER_POSITIVE_SHARE -> "AVG";
            case COUNT_EVENT_ROWS -> "COUNT";
            case EVENT_FLAG_SHARE -> "AVG";
            case OTHER -> "SUM";
        };
    }

    private String filtersJson(List<AnalyticsFilter> filters) {
        if (filters == null || filters.isEmpty()) {
            return null;
        }
        try {
            return objectMapper.writeValueAsString(filters);
        } catch (JsonProcessingException e) {
            throw new BizException("无法序列化问数筛选为指标限定");
        }
    }

    private String uniqueMetricCode(long projectId, String base) {
        String code = base;
        int suffix = 1;
        while (metricMapper.selectCount(new LambdaQueryWrapper<SemMetric>()
                .eq(SemMetric::getProjectId, projectId)
                .eq(SemMetric::getCode, code)) > 0) {
            code = base + "_" + suffix++;
        }
        return code;
    }

    private String uniqueDimensionCode(long projectId, String base) {
        String code = base;
        int suffix = 1;
        while (dimensionMapper.selectCount(new LambdaQueryWrapper<SemDimension>()
                .eq(SemDimension::getProjectId, projectId)
                .eq(SemDimension::getCode, code)) > 0) {
            code = base + "_" + suffix++;
        }
        return code;
    }

    private static String label(String name, String code) {
        if (StringUtils.hasText(name) && StringUtils.hasText(code)) {
            return name + "(" + code + ")";
        }
        return StringUtils.hasText(name) ? name : code;
    }

    private static String excerpt(String question) {
        if (question == null) {
            return "";
        }
        String q = question.trim().replaceAll("\\s+", " ");
        return q.length() <= 120 ? q : q.substring(0, 117) + "…";
    }

    private static String truncate(String s) {
        return s.length() <= 500 ? s : s.substring(0, 497) + "…";
    }

    public record MaintenanceReport(
            List<String> reusedDimensions,
            List<String> createdDimensions,
            List<String> reusedMetrics,
            List<String> createdMetrics) {

        static MaintenanceReport empty() {
            return new MaintenanceReport(List.of(), List.of(), List.of(), List.of());
        }

        boolean isEmpty() {
            return reusedDimensions.isEmpty() && createdDimensions.isEmpty()
                    && reusedMetrics.isEmpty() && createdMetrics.isEmpty();
        }
    }
}