package com.wisedata.core.semantic.osi;

import com.wisedata.common.context.ProjectContextHolder;
import com.wisedata.common.enums.MetricExpressionKind;
import com.wisedata.common.enums.MetricType;
import com.wisedata.core.dataset.DatasetService;
import com.wisedata.core.entity.DsDataset;
import com.wisedata.core.entity.DsDatasetColumn;
import com.wisedata.core.entity.SemDerivedDataset;
import com.wisedata.core.entity.SemMetric;
import com.wisedata.core.semantic.SemanticDiscoveryService;
import com.wisedata.core.semantic.SemanticService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

@Service
@RequiredArgsConstructor
public class ReportSemanticBootstrapService {

    private final DatasetService datasetService;
    private final DerivedDatasetService derivedDatasetService;
    private final SemanticService semanticService;
    private final SemanticDiscoveryService semanticDiscoveryService;
    private final MaterializationVerifyService materializationVerifyService;

    @Transactional
    public Map<String, Object> bootstrapFromDataset(Long datasetId, String triggeredBy) {
        DsDataset ds = datasetService.getById(datasetId);
        if (ds == null) {
            throw new com.wisedata.common.exception.BizException("dataset not found");
        }
        semanticDiscoveryService.discoverFromDataset(datasetId, triggeredBy);
        SemDerivedDataset derived = new SemDerivedDataset();
        derived.setCode("report_" + ds.getCode());
        derived.setName(ds.getName() + " 报表模型");
        derived.setMaterializedDatasetId(datasetId);
        derived.setOrigin("MANUAL");
        derived.setDefinitionKind("STRUCTURED_ETL");
        derived = derivedDatasetService.saveDraft(derived);

        List<String> metricCodes = new ArrayList<>();
        for (DsDatasetColumn col : datasetService.listColumns(datasetId)) {
            if (col.getColumnName() == null || !isNumeric(col.getColumnType())) {
                continue;
            }
            SemMetric m = new SemMetric();
            m.setCode(derived.getCode() + "__" + col.getColumnName());
            m.setName(col.getColumnAlias() != null ? col.getColumnAlias() : col.getColumnName());
            m.setFormula("SUM(" + col.getColumnName() + ")");
            m.setAggFn("SUM");
            m.setMetricType(MetricType.ATOMIC.name());
            m.setExpressionKind(MetricExpressionKind.SQL_AGG.name());
            m.setSourceDatasetId(datasetId);
            m.setDerivedDatasetId(derived.getId());
            m = semanticService.saveMetricDraft(m);
            metricCodes.add(m.getCode());
        }
        Map<String, Object> verify = materializationVerifyService.verify(derived.getCode(), "LAYER");
        return Map.of(
                "derivedDatasetCode", derived.getCode(),
                "metricCodes", metricCodes,
                "verify", verify,
                "projectId", ProjectContextHolder.requireProjectId());
    }

    private static boolean isNumeric(String type) {
        if (type == null) {
            return false;
        }
        String u = type.toUpperCase();
        return u.contains("INT") || u.contains("DECIMAL") || u.contains("DOUBLE")
                || u.contains("FLOAT") || u.contains("NUMERIC") || u.contains("BIGINT");
    }
}