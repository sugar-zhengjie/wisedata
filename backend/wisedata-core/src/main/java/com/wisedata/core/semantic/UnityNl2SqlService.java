package com.wisedata.core.semantic;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.wisedata.core.dataset.DatasetService;
import com.wisedata.core.entity.DsDataset;
import com.wisedata.core.entity.DsDatasetColumn;
import com.wisedata.core.entity.SemBinding;
import com.wisedata.core.entity.SemMetric;
import com.wisedata.core.mapper.SemBindingMapper;
import com.wisedata.core.warehouse.WarehouseDatasetService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.*;

@Service
@RequiredArgsConstructor
public class UnityNl2SqlService {

    private final SemanticService semanticService;
    private final SemBindingMapper bindingMapper;
    private final UnityOntologyService ontologyService;
    private final DatasetService datasetService;
    private final WarehouseDatasetService warehouseDatasetService;

    public Map<String, Object> translate(String naturalLanguage) {
        String q = naturalLanguage != null ? naturalLanguage.trim() : "";
        List<SemMetric> published = semanticService.listPublishedMetrics();
        Optional<SemMetric> match = published.stream()
                .filter(m -> q.contains(m.getName()) || q.contains(m.getCode()))
                .findFirst();
        if (match.isEmpty() && !q.isBlank()) {
            String lower = q.toLowerCase(Locale.ROOT);
            match = published.stream()
                    .filter(m -> lower.contains(m.getCode().toLowerCase(Locale.ROOT)))
                    .findFirst();
        }
        if (match.isEmpty()) {
            return Map.of(
                    "success", false,
                    "usedSemanticLayer", false,
                    "estimatedAccuracy", ontologyService.estimateNl2SqlAccuracy(false),
                    "message", "未匹配已发布指标，请补充 Unity 语义绑定以降低 SQL 幻觉");
        }
        SemMetric metric = match.get();
        SemBinding binding = bindingMapper.selectOne(new LambdaQueryWrapper<SemBinding>()
                .eq(SemBinding::getLogicalType, "METRIC")
                .eq(SemBinding::getLogicalId, metric.getId())
                .eq(SemBinding::getStatus, "PUBLISHED")
                .last("LIMIT 1"));
        if (binding == null) {
            binding = bindingMapper.selectOne(new LambdaQueryWrapper<SemBinding>()
                    .eq(SemBinding::getLogicalType, "METRIC")
                    .eq(SemBinding::getLogicalId, metric.getId())
                    .last("LIMIT 1"));
        }
        String tableRef = "semantic_virtual";
        Long datasetId = binding != null ? binding.getDatasetId() : null;
        if (datasetId != null) {
            DsDataset ds = datasetService.getById(datasetId);
            String physical = datasetService.resolveWarehouseTable(ds);
            var wh = warehouseDatasetService.warehouse();
            tableRef = wh.quoteStatic(physical, wh.getDialect());
        }
        String column = binding != null && binding.getColumnName() != null
                ? binding.getColumnName()
                : metric.getCode();
        String quotedCol = quoteIdentifier(column);
        String formula = metric.getFormula() != null && !metric.getFormula().isBlank()
                ? metric.getFormula()
                : "SUM(" + quotedCol + ")";
        String groupCol = guessGroupColumn(q, datasetId);
        StringBuilder sql = new StringBuilder("SELECT ");
        if (groupCol != null) {
            sql.append(quoteIdentifier(groupCol)).append(", ");
        }
        sql.append(formula).append(" AS ").append(quoteIdentifier(metric.getCode()));
        sql.append(" FROM ").append(tableRef);
        if (groupCol != null) {
            sql.append(" GROUP BY ").append(quoteIdentifier(groupCol));
        }
        sql.append(" /* Unity Semantics: ").append(metric.getName()).append(" */");
        return Map.of(
                "success", true,
                "usedSemanticLayer", true,
                "estimatedAccuracy", ontologyService.estimateNl2SqlAccuracy(true),
                "metricCode", metric.getCode(),
                "metricName", metric.getName(),
                "datasetId", datasetId != null ? datasetId : 0,
                "groupBy", groupCol != null ? groupCol : "",
                "sql", sql.toString());
    }

    private String quoteIdentifier(String name) {
        var wh = warehouseDatasetService.warehouse();
        return wh.quoteStatic(name, wh.getDialect());
    }

    private String guessGroupColumn(String question, Long datasetId) {
        if (datasetId == null || question == null) {
            return null;
        }
        boolean wantsGroup = question.contains("按") || question.contains("分组")
                || question.contains("维度") || question.contains("趋势");
        if (!wantsGroup) {
            return null;
        }
        List<DsDatasetColumn> cols = datasetService.listColumns(datasetId);
        for (DsDatasetColumn c : cols) {
            String n = c.getColumnName();
            if (n != null && question.contains(n)) {
                return n;
            }
            if (c.getColumnAlias() != null && question.contains(c.getColumnAlias())) {
                return c.getColumnName();
            }
        }
        return cols.stream()
                .filter(c -> c.getColumnName() != null
                        && (c.getColumnName().contains("date") || c.getColumnName().contains("day")
                        || c.getColumnName().contains("region") || c.getColumnName().contains("area")))
                .map(DsDatasetColumn::getColumnName)
                .findFirst()
                .orElse(null);
    }
}