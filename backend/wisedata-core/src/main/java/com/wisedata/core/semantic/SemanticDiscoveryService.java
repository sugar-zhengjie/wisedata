package com.wisedata.core.semantic;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.wisedata.common.enums.DatasetLayer;
import com.wisedata.common.enums.MetricType;
import com.wisedata.common.enums.SemanticStatus;
import com.wisedata.core.config.SemanticProperties;
import com.wisedata.core.warehouse.WarehouseLayerIntentHelper;
import com.wisedata.common.exception.BizException;
import com.wisedata.common.context.ProjectContextHolder;
import com.wisedata.common.web.PageQuery;
import com.wisedata.common.web.PageResult;
import com.wisedata.core.persistence.MapperPage;
import com.wisedata.core.dataset.DatasetService;
import com.wisedata.core.entity.*;
import com.wisedata.core.mapper.*;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.time.LocalDateTime;
import java.util.*;

@Slf4j
@Service
@RequiredArgsConstructor
public class SemanticDiscoveryService {

    private static final String ORIGIN_AUTO = "AUTO";
    private static final Set<String> NUMERIC_TYPES = Set.of(
            "BIGINT", "INT", "INTEGER", "DECIMAL", "DOUBLE", "FLOAT", "NUMERIC", "NUMBER");

    private final DatasetService datasetService;
    private final SemMetricMapper metricMapper;
    private final SemDimensionMapper dimensionMapper;
    private final SemEntityMapper entityMapper;
    private final SemBindingMapper bindingMapper;
    private final SemDiscoverRunMapper discoverRunMapper;
    private final ObjectMapper objectMapper;
    private final SemanticProperties semanticProperties;

    @Transactional
    public SemDiscoverRun discoverFromDataset(Long datasetId, String triggeredBy) {
        datasetService.assertWarehouseSemanticDataset(datasetId);
        DsDataset dataset = datasetService.getById(datasetId);
        if (dataset == null) {
            throw new BizException("dataset not found");
        }
        if ("ODS".equalsIgnoreCase(dataset.getLayer()) && !semanticProperties.isOdsAutoDiscover()) {
            throw new BizException("已关闭 ODS 自动语义发现");
        }
        boolean allowMetrics = layerAllowsAutoMetrics(dataset.getLayer());
        List<DsDatasetColumn> columns = datasetService.listColumns(datasetId);
        if (columns.isEmpty()) {
            throw new BizException("dataset has no columns");
        }

        ensureDatasetEntity(dataset, triggeredBy);
        Long projectId = dataset.getProjectId() != null ? dataset.getProjectId() : ProjectContextHolder.requireProjectId();

        int metrics = 0;
        int dimensions = 0;
        int bindings = 0;
        List<String> notes = new ArrayList<>();

        for (DsDatasetColumn col : columns) {
            String code = semanticCode(datasetId, col.getColumnName());
            String displayName = StringUtils.hasText(col.getColumnAlias()) ? col.getColumnAlias() : col.getColumnName();
            boolean numeric = isNumeric(col.getColumnType());
            double confidence = numeric ? 0.72 : 0.78;
            if (StringUtils.hasText(col.getColumnComment())) {
                confidence += 0.08;
            }

            if (numeric) {
                if (!allowMetrics) {
                    notes.add("metric_skipped_layer:" + code);
                    continue;
                }
                SemMetric existing = findMetricByCode(projectId, code);
                if (existing == null) {
                    SemMetric m = new SemMetric();
                    m.setProjectId(projectId);
                    m.setCode(code);
                    m.setName(displayName);
                    m.setFormula("SUM(" + col.getColumnName() + ")");
                    m.setMetricType(MetricType.ATOMIC.name());
                    m.setAggFn("SUM");
                    m.setDescription(autoDescription(dataset, col, "指标候选"));
                    m.setOrigin(ORIGIN_AUTO);
                    m.setConfidence(Math.min(confidence, 0.95));
                    m.setSourceDatasetId(datasetId);
                    m.setStatus(SemanticStatus.DRAFT.name());
                    m.setVersionNo(0);
                    m.setCreatedAt(LocalDateTime.now());
                    metricMapper.insert(m);
                    bindings += upsertBinding("METRIC", m.getId(), datasetId, col.getColumnName(), confidence);
                    metrics++;
                    notes.add("metric:" + code);
                } else if (ORIGIN_AUTO.equals(existing.getOrigin())) {
                    bindings += upsertBinding("METRIC", existing.getId(), datasetId, col.getColumnName(), confidence);
                }
                continue;
            }
            {
                SemDimension existing = findDimensionByCode(projectId, code);
                if (existing == null) {
                    SemDimension d = new SemDimension();
                    d.setProjectId(projectId);
                    d.setCode(code);
                    d.setName(displayName);
                    d.setDescription(autoDescription(dataset, col, "维度候选"));
                    d.setOrigin(ORIGIN_AUTO);
                    d.setConfidence(Math.min(confidence, 0.95));
                    d.setSourceDatasetId(datasetId);
                    d.setStatus(SemanticStatus.DRAFT.name());
                    d.setVersionNo(0);
                    d.setCreatedAt(LocalDateTime.now());
                    dimensionMapper.insert(d);
                    bindings += upsertBinding("DIMENSION", d.getId(), datasetId, col.getColumnName(), confidence);
                    dimensions++;
                    notes.add("dimension:" + code);
                } else if (ORIGIN_AUTO.equals(existing.getOrigin())) {
                    bindings += upsertBinding("DIMENSION", existing.getId(), datasetId, col.getColumnName(), confidence);
                }
            }
        }

        SemDiscoverRun run = new SemDiscoverRun();
        run.setProjectId(ProjectContextHolder.requireProjectId());
        run.setSourceType("DATASET");
        run.setSourceId(datasetId);
        run.setTriggeredBy(triggeredBy);
        run.setMetricsCreated(metrics);
        run.setDimensionsCreated(dimensions);
        run.setBindingsCreated(bindings);
        run.setCreatedAt(LocalDateTime.now());
        try {
            run.setSummaryJson(objectMapper.writeValueAsString(Map.of(
                    "datasetCode", dataset.getCode(),
                    "notes", notes)));
        } catch (Exception e) {
            run.setSummaryJson("[]");
        }
        discoverRunMapper.insert(run);
        return run;
    }

    public List<SemDiscoverRun> listDiscoverRuns(int limit) {
        return discoverRunMapper.selectList(new LambdaQueryWrapper<SemDiscoverRun>()
                .eq(SemDiscoverRun::getProjectId, ProjectContextHolder.requireProjectId())
                .orderByDesc(SemDiscoverRun::getId)
                .last("LIMIT " + Math.min(limit, 200)));
    }

    public PageResult<SemDiscoverRun> pageDiscoverRuns(PageQuery query) {
        return MapperPage.select(discoverRunMapper, new LambdaQueryWrapper<SemDiscoverRun>()
                .eq(SemDiscoverRun::getProjectId, ProjectContextHolder.requireProjectId())
                .orderByDesc(SemDiscoverRun::getId), query);
    }

    private void ensureDatasetEntity(DsDataset dataset, String triggeredBy) {
        String code = "entity_ds_" + dataset.getId();
        Long projectId = dataset.getProjectId() != null ? dataset.getProjectId() : ProjectContextHolder.requireProjectId();
        SemEntity existing = entityMapper.selectOne(new LambdaQueryWrapper<SemEntity>()
                .eq(SemEntity::getProjectId, projectId)
                .eq(SemEntity::getCode, code)
                .last("LIMIT 1"));
        if (existing != null) {
            return;
        }
        SemEntity e = new SemEntity();
        e.setProjectId(projectId);
        e.setCode(code);
        e.setName(dataset.getName());
        e.setDescription("自动发现业务实体，关联数据集 " + dataset.getCode());
        e.setOrigin(ORIGIN_AUTO);
        e.setConfidence(0.7);
        e.setSourceDatasetId(dataset.getId());
        e.setStatus(SemanticStatus.DRAFT.name());
        e.setVersionNo(0);
        e.setCreatedAt(LocalDateTime.now());
        e.setUpdatedAt(LocalDateTime.now());
        entityMapper.insert(e);
    }

    private int upsertBinding(String logicalType, Long logicalId, Long datasetId, String column, double confidence) {
        SemBinding found = bindingMapper.selectOne(new LambdaQueryWrapper<SemBinding>()
                .eq(SemBinding::getLogicalType, logicalType)
                .eq(SemBinding::getLogicalId, logicalId)
                .eq(SemBinding::getDatasetId, datasetId)
                .eq(SemBinding::getColumnName, column)
                .last("LIMIT 1"));
        if (found != null) {
            return 0;
        }
        SemBinding b = new SemBinding();
        b.setLogicalType(logicalType);
        b.setLogicalId(logicalId);
        b.setDatasetId(datasetId);
        b.setColumnName(column);
        b.setStatus(SemanticStatus.DRAFT.name());
        b.setOrigin(ORIGIN_AUTO);
        b.setConfidence(confidence);
        b.setVersionNo(0);
        bindingMapper.insert(b);
        return 1;
    }

    private String semanticCode(Long datasetId, String columnName) {
        String safe = columnName.replaceAll("[^a-zA-Z0-9_]", "_").toLowerCase(Locale.ROOT);
        return "ds" + datasetId + "_" + safe;
    }

    private boolean layerAllowsAutoMetrics(String layer) {
        if (layer == null || layer.isBlank()) {
            return false;
        }
        if ("ODS".equalsIgnoreCase(layer)) {
            return semanticProperties.isOdsAutoDiscoverMetrics();
        }
        String min = semanticProperties.getDiscoverMetricsFromLayer();
        if (min == null || min.isBlank()) {
            min = DatasetLayer.DWD.name();
        }
        int minIdx = WarehouseLayerIntentHelper.indexOfLayer(min.trim());
        int layerIdx = WarehouseLayerIntentHelper.indexOfLayer(layer);
        if (layerIdx < 0) {
            return false;
        }
        if (minIdx < 0) {
            return layerIdx >= WarehouseLayerIntentHelper.indexOfLayer(DatasetLayer.DWD.name());
        }
        return layerIdx >= minIdx;
    }

    private boolean isNumeric(String type) {
        if (type == null) {
            return false;
        }
        String t = type.toUpperCase(Locale.ROOT);
        return NUMERIC_TYPES.stream().anyMatch(t::contains);
    }

    private String autoDescription(DsDataset dataset, DsDatasetColumn col, String kind) {
        return "[AUTO] " + kind + " · 数据集 " + dataset.getCode()
                + " · 列 " + col.getColumnName()
                + (col.getColumnComment() != null ? " · " + col.getColumnComment() : "")
                + " · 请人工核对后发布";
    }

    private SemMetric findMetricByCode(Long projectId, String code) {
        return metricMapper.selectOne(new LambdaQueryWrapper<SemMetric>()
                .eq(SemMetric::getProjectId, projectId)
                .eq(SemMetric::getCode, code)
                .orderByDesc(SemMetric::getId)
                .last("LIMIT 1"));
    }

    private SemDimension findDimensionByCode(Long projectId, String code) {
        return dimensionMapper.selectOne(new LambdaQueryWrapper<SemDimension>()
                .eq(SemDimension::getProjectId, projectId)
                .eq(SemDimension::getCode, code)
                .orderByDesc(SemDimension::getId)
                .last("LIMIT 1"));
    }
}