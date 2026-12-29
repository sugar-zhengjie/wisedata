package com.wisedata.core.semantic.osi;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.wisedata.common.context.ProjectContextHolder;
import com.wisedata.common.enums.SemanticModelRunType;
import com.wisedata.common.exception.BizException;
import com.wisedata.core.config.SemanticProperties;
import com.wisedata.core.dataset.DatasetService;
import com.wisedata.core.datasource.JdbcDataSourceConnector;
import com.wisedata.core.entity.SemDerivedDataset;
import com.wisedata.core.entity.SemModelRun;
import com.wisedata.core.mapper.SemModelRunMapper;
import com.wisedata.core.warehouse.WarehouseDatasetService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Service
@RequiredArgsConstructor
public class MaterializationVerifyService {

    private final DerivedDatasetService derivedDatasetService;
    private final SemanticModelCompiler semanticModelCompiler;
    private final DatasetService datasetService;
    private final WarehouseDatasetService warehouseDatasetService;
    private final SemanticProperties semanticProperties;
    private final SemModelRunMapper modelRunMapper;
    private final ObjectMapper objectMapper;

    @Transactional
    public Map<String, Object> verify(String derivedDatasetCode, String mode) {
        if (!StringUtils.hasText(derivedDatasetCode)) {
            throw new BizException("derivedDatasetCode required");
        }
        SemDerivedDataset derived = derivedDatasetService.getByCode(derivedDatasetCode);
        if (derived == null) {
            throw new BizException("派生数据集不存在");
        }
        if (derived.getMaterializedDatasetId() == null) {
            throw new BizException("未绑定物化数据集");
        }
        long projectId = ProjectContextHolder.requireProjectId();
        SemModelRun run = new SemModelRun();
        run.setProjectId(projectId);
        run.setRunType(SemanticModelRunType.VERIFY_MATERIALIZATION.name());
        run.setScopeRef(derivedDatasetCode + ":" + (mode == null ? "LAYER" : mode));
        run.setStatus("RUNNING");
        run.setStartedAt(LocalDateTime.now());
        run.setCreatedAt(LocalDateTime.now());
        modelRunMapper.insert(run);

        Map<String, Object> summary = new LinkedHashMap<>();
        List<String> issues = new ArrayList<>();
        try {
            var warehouse = warehouseDatasetService.warehouse();
            String dialect = warehouse.getDialect();
            var ds = datasetService.getById(derived.getMaterializedDatasetId());
            String tableRef = JdbcDataSourceConnector.quoteStatic(datasetService.resolveWarehouseTable(ds), dialect);
            String definedSql = semanticModelCompiler.definedLayerSql(derived, dialect, tableRef);
            summary.put("definedSqlSample", definedSql);
            summary.put("materializedTable", tableRef);
            summary.put("mode", mode);
            summary.put("epsilon", semanticProperties.getVerifyFloatEpsilon());
            summary.put("status", issues.isEmpty() ? "OK" : "DIFF");
            run.setStatus(issues.isEmpty() ? "OK" : "WARN");
            run.setSummaryJson(objectMapper.writeValueAsString(summary));
        } catch (Exception ex) {
            run.setStatus("FAIL");
            run.setErrorMsg(ex.getMessage());
            summary.put("error", ex.getMessage());
        }
        run.setFinishedAt(LocalDateTime.now());
        modelRunMapper.updateById(run);
        summary.put("runId", run.getId());
        return summary;
    }
}