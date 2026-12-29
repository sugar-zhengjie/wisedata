package com.wisedata.core.warehouse;

import com.wisedata.common.context.ProjectContextHolder;
import com.wisedata.common.enums.DatasetLayer;
import com.wisedata.common.enums.StorageType;
import com.wisedata.common.exception.BizException;
import com.wisedata.core.datasource.model.ColumnSchema;
import com.wisedata.core.dataset.DatasetService;
import com.wisedata.core.dataset.dto.DatasetColumnRequest;
import com.wisedata.core.dataset.dto.DatasetRequest;
import com.wisedata.core.entity.DsDataset;
import com.wisedata.core.knowledge.SchemaVectorService;
import com.wisedata.core.project.PlatformProjectService;
import com.wisedata.core.semantic.SemanticDiscoveryService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.util.ArrayList;
import java.util.List;

@Slf4j
@Service
@RequiredArgsConstructor
public class LayerDatasetRegistrar {

    private final DatasetService datasetService;
    private final PlatformProjectService platformProjectService;
    private final LineageRecorder lineageRecorder;
    private final SchemaVectorService schemaVectorService;
    private final SemanticDiscoveryService semanticDiscoveryService;
    private final com.wisedata.core.semantic.osi.EtlSemanticExtractor etlSemanticExtractor;

    @Transactional
    public DsDataset registerNodeOutput(String targetLayer,
                                        String outputDatasetCode,
                                        String warehouseTable,
                                        List<ColumnSchema> columns,
                                        long rowCount,
                                        List<Long> upstreamDatasetIds,
                                        Long flowId,
                                        String nodeKey,
                                        String datasetName) {
        if (!StringUtils.hasText(targetLayer) || !StringUtils.hasText(outputDatasetCode)) {
            return null;
        }
        String layer = WarehouseTableNaming.normalizeLayer(targetLayer);
        String code = WarehouseTableNaming.normalizeCode(outputDatasetCode);
        String projectCode = platformProjectService.resolveContextProject().getCode();
        String storageRef = StringUtils.hasText(warehouseTable)
                ? warehouseTable
                : WarehouseTableNaming.tableName(projectCode, layer, code);

        DsDataset existing = datasetService.findByProjectAndCode(code);
        SchemaVectorService.DatasetSchemaSnapshot schemaBefore = existing != null
                ? schemaVectorService.captureDatasetSchemaSnapshot(existing.getId())
                : null;
        DatasetRequest req = new DatasetRequest();
        if (existing != null) {
            req.setId(existing.getId());
            req.setName(existing.getName());
        } else {
            req.setName(StringUtils.hasText(datasetName) ? datasetName : layer + " " + code);
        }
        req.setCode(code);
        req.setLayer(layer);
        req.setStorageType(StorageType.WAREHOUSE_TABLE.name());
        req.setStorageRef(storageRef);
        req.setColumns(toColumnRequests(columns));
        DsDataset saved = datasetService.save(req);
        datasetService.updateRowCount(saved.getId(), rowCount);

        lineageRecorder.linkManyToOne(upstreamDatasetIds, saved.getId());
        lineageRecorder.producedByFlowNode(flowId, nodeKey, saved.getId());
        schemaVectorService.scheduleReindexAfterCommit(saved.getId(), schemaBefore);
        if (DatasetLayer.isWarehouseSemanticLayer(layer)) {
            try {
                semanticDiscoveryService.discoverFromDataset(saved.getId(), "etl-node");
                etlSemanticExtractor.extractAfterDatasetRegister(flowId, nodeKey, saved.getId());
            } catch (Exception e) {
                log.warn("semantic discover after {} register skipped: {}", layer, e.getMessage());
            }
        }
        return saved;
    }

    private List<DatasetColumnRequest> toColumnRequests(List<ColumnSchema> columns) {
        if (columns == null) {
            return List.of();
        }
        List<DatasetColumnRequest> list = new ArrayList<>();
        int pos = 0;
        for (ColumnSchema col : columns) {
            DatasetColumnRequest c = new DatasetColumnRequest();
            c.setColumnName(col.getName());
            c.setColumnType(col.getType());
            c.setNullableFlag(col.isNullable() ? Boolean.TRUE : Boolean.FALSE);
            c.setColumnComment(col.getComment());
            c.setOrdinalPos(pos++);
            list.add(c);
        }
        return list;
    }
}