package com.wisedata.core.semantic;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.wisedata.common.enums.MetricType;
import com.wisedata.common.enums.SemanticStatus;
import com.wisedata.common.exception.BizException;
import com.wisedata.common.context.ProjectContextHolder;
import com.wisedata.core.analytics.dto.AnalyticsFilter;
import com.wisedata.core.entity.SemBinding;
import com.wisedata.core.entity.SemDimension;
import com.wisedata.core.entity.SemMetric;
import com.wisedata.core.mapper.SemBindingMapper;
import com.wisedata.core.mapper.SemDimensionMapper;
import com.wisedata.core.mapper.SemMetricMapper;
import com.wisedata.core.semantic.dto.DeriveDimensionFromMetricRequest;
import com.wisedata.core.semantic.dto.DeriveMetricFromDimensionRequest;
import com.wisedata.core.semantic.dto.SemanticDeriveResult;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Objects;
import java.util.Locale;

@Service
@RequiredArgsConstructor
public class SemanticDeriveService {

    private static final String ORIGIN_DERIVED = "DERIVED";

    private final SemDimensionMapper dimensionMapper;
    private final SemMetricMapper metricMapper;
    private final SemBindingMapper bindingMapper;
    private final SemanticService semanticService;
    private final ObjectMapper objectMapper;

    @Transactional
    public SemanticDeriveResult deriveMetricFromDimension(Long dimensionId, DeriveMetricFromDimensionRequest request) {
        if (request == null) {
            request = new DeriveMetricFromDimensionRequest();
        }
        SemDimension source = requireDimension(dimensionId);
        List<SemBinding> dimBindings = listBindings("DIMENSION", dimensionId);
        if (dimBindings.isEmpty() && source.getSourceDatasetId() == null) {
            throw new BizException("维度无物理绑定且未关联数据集，无法派生指标");
        }

        String flagColumn = StringUtils.hasText(request.getFlagColumn())
                ? request.getFlagColumn().trim()
                : primaryColumn(dimBindings);
        Long datasetId = source.getSourceDatasetId() != null
                ? source.getSourceDatasetId()
                : dimBindings.get(0).getDatasetId();

        String template = normalizeTemplate(request.getTemplate());
        String code = uniqueMetricCode(
                StringUtils.hasText(request.getCode()) ? request.getCode().trim() : source.getCode() + "_m");
        String name = StringUtils.hasText(request.getName())
                ? request.getName().trim()
                : source.getName() + "（派生指标）";

        SemMetric metric = new SemMetric();
        metric.setCode(code);
        metric.setName(name);
        metric.setSourceDatasetId(datasetId);
        metric.setOrigin(ORIGIN_DERIVED);
        metric.setMetricType(MetricType.ATOMIC.name());
        metric.setDescription("[派生自维度 " + source.getCode() + " #" + source.getId() + "] "
                + (source.getDescription() != null ? source.getDescription() : "请核对公式与业务限定后发布"));

        switch (template) {
            case "FLAG_COUNT_DISTINCT" -> applyFlagCountDistinct(metric, request, flagColumn);
            case "FLAG_COUNT_ROWS" -> applyFlagCountRows(metric, request, flagColumn);
            case "NUMERIC_SUM" -> applyNumericSum(metric, flagColumn);
            case "NUMERIC_COUNT_DISTINCT" -> applyNumericCountDistinct(metric, flagColumn);
            default -> throw new BizException("不支持的派生模板: " + template);
        }

        metric = semanticService.saveMetricDraft(metric);
        int copied = copyBindings(dimBindings, datasetId, "METRIC", metric.getId(), flagColumn);

        return new SemanticDeriveResult(source.getId(), null, metric, source, copied);
    }

    @Transactional
    public SemanticDeriveResult deriveDimensionFromMetric(Long metricId, DeriveDimensionFromMetricRequest request) {
        if (request == null) {
            request = new DeriveDimensionFromMetricRequest();
        }
        SemMetric source = requireMetric(metricId);
        List<SemBinding> metricBindings = listBindings("METRIC", metricId);

        String code = uniqueDimensionCode(
                StringUtils.hasText(request.getCode()) ? request.getCode().trim() : source.getCode() + "_d");
        String name = StringUtils.hasText(request.getName())
                ? request.getName().trim()
                : source.getName() + "（派生维度）";

        SemDimension dimension = new SemDimension();
        dimension.setCode(code);
        dimension.setName(name);
        dimension.setSourceDatasetId(source.getSourceDatasetId());
        dimension.setOrigin(ORIGIN_DERIVED);
        dimension.setDescription("[派生自指标 " + source.getCode() + " #" + source.getId() + "] "
                + (source.getDescription() != null ? source.getDescription() : "请核对绑定后发布"));
        dimension.setConfidence(source.getConfidence());
        dimension = semanticService.saveDimensionDraft(dimension);

        int copied = copyBindings(metricBindings, source.getSourceDatasetId(), "DIMENSION", dimension.getId(), null);

        return new SemanticDeriveResult(null, source.getId(), source, dimension, copied);
    }

    private void applyFlagCountDistinct(SemMetric metric, DeriveMetricFromDimensionRequest request, String flagColumn) {
        String grain = StringUtils.hasText(request.getGrainColumn()) ? request.getGrainColumn().trim() : "patient_id";
        String flagValue = StringUtils.hasText(request.getFlagValue()) ? request.getFlagValue().trim() : "Y";
        metric.setAggFn("COUNT");
        metric.setFormula("COUNT(DISTINCT " + grain + ")");
        metric.setModifierJson(filtersJson(flagColumn, flagValue));
    }

    private void applyFlagCountRows(SemMetric metric, DeriveMetricFromDimensionRequest request, String flagColumn) {
        String flagValue = StringUtils.hasText(request.getFlagValue()) ? request.getFlagValue().trim() : "Y";
        metric.setAggFn("COUNT");
        metric.setFormula("COUNT(*)");
        metric.setModifierJson(filtersJson(flagColumn, flagValue));
    }

    private void applyNumericSum(SemMetric metric, String column) {
        if (!StringUtils.hasText(column)) {
            throw new BizException("无法确定数值列，请为维度配置物理绑定或指定 flagColumn");
        }
        metric.setAggFn("SUM");
        metric.setFormula("SUM(" + column + ")");
    }

    private void applyNumericCountDistinct(SemMetric metric, String column) {
        if (!StringUtils.hasText(column)) {
            throw new BizException("无法确定列名，请为维度配置物理绑定或指定 flagColumn");
        }
        metric.setAggFn("COUNT");
        metric.setFormula("COUNT(DISTINCT " + column + ")");
    }

    private String filtersJson(String column, String value) {
        AnalyticsFilter f = new AnalyticsFilter();
        f.setColumn(column);
        f.setOp("eq");
        f.setValue(value);
        try {
            return objectMapper.writeValueAsString(List.of(f));
        } catch (JsonProcessingException e) {
            throw new BizException("无法生成业务限定 JSON");
        }
    }

    private int copyBindings(List<SemBinding> source, Long fallbackDatasetId, String logicalType, Long logicalId,
                             String ensureColumn) {
        int n = 0;
        boolean copied = false;
        for (SemBinding b : source) {
            if (insertBindingCopy(b, logicalType, logicalId)) {
                n++;
                copied = true;
            }
        }
        if (!copied && StringUtils.hasText(ensureColumn) && fallbackDatasetId != null) {
            SemBinding b = new SemBinding();
            b.setDatasetId(fallbackDatasetId);
            b.setColumnName(ensureColumn);
            if (insertBindingCopy(b, logicalType, logicalId)) {
                n++;
            }
        }
        return n;
    }

    private boolean insertBindingCopy(SemBinding template, String logicalType, Long logicalId) {
        if (template.getDatasetId() == null || !StringUtils.hasText(template.getColumnName())) {
            return false;
        }
        Long count = bindingMapper.selectCount(new LambdaQueryWrapper<SemBinding>()
                .eq(SemBinding::getLogicalType, logicalType)
                .eq(SemBinding::getLogicalId, logicalId)
                .eq(SemBinding::getDatasetId, template.getDatasetId())
                .eq(SemBinding::getColumnName, template.getColumnName()));
        if (count != null && count > 0) {
            return false;
        }
        SemBinding b = new SemBinding();
        b.setLogicalType(logicalType);
        b.setLogicalId(logicalId);
        b.setDatasetId(template.getDatasetId());
        b.setColumnName(template.getColumnName());
        b.setVolumeId(template.getVolumeId());
        b.setArtifactId(template.getArtifactId());
        b.setStatus(SemanticStatus.DRAFT.name());
        b.setOrigin(ORIGIN_DERIVED);
        b.setConfidence(template.getConfidence());
        b.setVersionNo(0);
        bindingMapper.insert(b);
        return true;
    }

    private List<SemBinding> listBindings(String logicalType, Long logicalId) {
        return bindingMapper.selectList(new LambdaQueryWrapper<SemBinding>()
                .eq(SemBinding::getLogicalType, logicalType)
                .eq(SemBinding::getLogicalId, logicalId));
    }

    private static String primaryColumn(List<SemBinding> bindings) {
        for (SemBinding b : bindings) {
            if (StringUtils.hasText(b.getColumnName())) {
                return b.getColumnName().trim();
            }
        }
        return null;
    }

    private static String normalizeTemplate(String raw) {
        if (!StringUtils.hasText(raw)) {
            return "FLAG_COUNT_DISTINCT";
        }
        return raw.trim().toUpperCase(Locale.ROOT);
    }

    private String uniqueMetricCode(String base) {
        long projectId = ProjectContextHolder.requireProjectId();
        String code = base;
        int suffix = 1;
        while (metricMapper.selectCount(new LambdaQueryWrapper<SemMetric>()
                .eq(SemMetric::getProjectId, projectId)
                .eq(SemMetric::getCode, code)) > 0) {
            code = base + "_" + suffix++;
        }
        return code;
    }

    private String uniqueDimensionCode(String base) {
        long projectId = ProjectContextHolder.requireProjectId();
        String code = base;
        int suffix = 1;
        while (dimensionMapper.selectCount(new LambdaQueryWrapper<SemDimension>()
                .eq(SemDimension::getProjectId, projectId)
                .eq(SemDimension::getCode, code)) > 0) {
            code = base + "_" + suffix++;
        }
        return code;
    }

    private SemDimension requireDimension(Long id) {
        SemDimension d = dimensionMapper.selectById(id);
        long pid = ProjectContextHolder.requireProjectId();
        if (d == null || d.getProjectId() == null || !Objects.equals(d.getProjectId(), pid)) {
            throw new BizException("维度不存在");
        }
        return d;
    }

    private SemMetric requireMetric(Long id) {
        SemMetric m = metricMapper.selectById(id);
        long pid = ProjectContextHolder.requireProjectId();
        if (m == null || m.getProjectId() == null || !Objects.equals(m.getProjectId(), pid)) {
            throw new BizException("指标不存在");
        }
        return m;
    }
}