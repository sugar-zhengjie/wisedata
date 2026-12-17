package com.wisedata.core.semantic;

import com.wisedata.common.context.ProjectContextHolder;
import com.wisedata.common.exception.BizException;
import com.wisedata.core.entity.PlatformProject;
import com.wisedata.core.mapper.PlatformProjectMapper;
import com.wisedata.core.warehouse.WarehouseTableNaming;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class MetricMaterializePlanner {

    private final PlatformProjectMapper projectMapper;

    public Map<String, Object> plan(String tableCode, List<String> dimensionColumns, List<String> metricColumns) {
        if (tableCode == null || tableCode.isBlank()) {
            throw new BizException("tableCode is required");
        }
        if (metricColumns == null || metricColumns.isEmpty()) {
            throw new BizException("至少需要一个指标列");
        }
        long projectId = ProjectContextHolder.requireProjectId();
        PlatformProject project = projectMapper.selectById(projectId);
        String projectCode = project != null && project.getCode() != null ? project.getCode() : "default";
        String normalized = WarehouseTableNaming.normalizeCode(tableCode);
        String tableName = WarehouseTableNaming.tableName(projectCode, "DWS", normalized);

        List<String> cols = new ArrayList<>();
        if (dimensionColumns != null) {
            cols.addAll(dimensionColumns);
        }
        cols.addAll(metricColumns);

        StringBuilder ddl = new StringBuilder("CREATE TABLE IF NOT EXISTS `").append(tableName).append("` (\n");
        ddl.append("  id BIGINT AUTO_INCREMENT PRIMARY KEY");
        for (String col : cols) {
            ddl.append(",\n  `").append(col).append("` DOUBLE NULL");
        }
        ddl.append("\n);");

        Map<String, Object> etlDraft = new LinkedHashMap<>();
        etlDraft.put("name", "dws_" + normalized);
        etlDraft.put("description", "指标汇总表草案");
        etlDraft.put("nodes", List.of(
                Map.of("nodeKey", "input", "nodeType", "INPUT"),
                Map.of("nodeKey", "agg", "nodeType", "GROUP_AGGREGATE",
                        "prompt", "GROUP BY " + joinDims(dimensionColumns) + " 聚合 " + joinDims(metricColumns)),
                Map.of("nodeKey", "output", "nodeType", "OUTPUT", "targetLayer", "DWS", "outputDatasetCode", normalized)
        ));
        etlDraft.put("edges", List.of(
                Map.of("from", "input", "to", "agg"),
                Map.of("from", "agg", "to", "output")
        ));

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("tableName", tableName);
        result.put("layer", "DWS");
        result.put("datasetCode", normalized);
        result.put("ddl", ddl.toString());
        result.put("dimensionColumns", dimensionColumns == null ? List.of() : dimensionColumns);
        result.put("metricColumns", metricColumns);
        result.put("etlFlowDraft", etlDraft);
        return result;
    }

    private static String joinDims(List<String> dims) {
        if (dims == null || dims.isEmpty()) {
            return "1";
        }
        return dims.stream().map(d -> "`" + d + "`").collect(Collectors.joining(", "));
    }
}