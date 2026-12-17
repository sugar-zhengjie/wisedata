package com.wisedata.core.warehouse;

import com.wisedata.common.enums.DatasetLayer;
import com.wisedata.common.enums.StorageType;
import com.wisedata.core.dataset.DatasetService;
import com.wisedata.core.dataset.dto.DatasetColumnRequest;
import com.wisedata.core.dataset.dto.DatasetRequest;
import com.wisedata.core.datasource.model.ColumnSchema;
import com.wisedata.core.entity.DsDataset;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import com.wisedata.core.entity.DsDatasetColumn;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * 为每个 ETL 节点运行结果在数据集目录登记/更新 ETL 分层数据集（项目内隔离）。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class EtlNodeDatasetRegistrar {

    private final DatasetService datasetService;
    private final LineageRecorder lineageRecorder;

    @Transactional
    public DsDataset registerNodeSnapshot(long flowId,
                                          String flowName,
                                          String nodeKey,
                                          String nodeName,
                                          String warehouseTable,
                                          List<ColumnSchema> columns,
                                          long rowCount,
                                          List<Long> upstreamDatasetIds) {
        if (!StringUtils.hasText(warehouseTable) || !StringUtils.hasText(nodeKey)) {
            return null;
        }
        String layer = DatasetLayer.ETL.name().toLowerCase(Locale.ROOT);
        String code = WarehouseTableNaming.etlNodeDatasetCode(flowId, nodeKey);
        DsDataset existing = datasetService.list().stream()
                .filter(d -> code.equals(d.getCode()))
                .findFirst()
                .orElse(null);

        DatasetRequest req = new DatasetRequest();
        if (existing != null) {
            req.setId(existing.getId());
        }
        String display = StringUtils.hasText(nodeName) ? nodeName : nodeKey;
        req.setName((StringUtils.hasText(flowName) ? flowName + " · " : "ETL · ") + display);
        req.setCode(code);
        req.setLayer(layer);
        req.setStorageType(StorageType.WAREHOUSE_TABLE.name());
        req.setStorageRef(warehouseTable);
        Long existingId = existing != null ? existing.getId() : null;
        req.setColumns(toColumnRequests(columns, upstreamDatasetIds, existingId));
        DsDataset saved = datasetService.save(req);
        datasetService.updateRowCount(saved.getId(), rowCount);
        if (upstreamDatasetIds != null && !upstreamDatasetIds.isEmpty()) {
            lineageRecorder.linkManyToOne(upstreamDatasetIds, saved.getId());
        }
        lineageRecorder.producedByFlowNode(flowId, nodeKey, saved.getId());
        return saved;
    }

    private List<DatasetColumnRequest> toColumnRequests(List<ColumnSchema> columns,
                                                        List<Long> upstreamDatasetIds,
                                                        Long existingDatasetId) {
        if (columns == null) {
            return List.of();
        }
        Map<String, String> aliasByPhysical = collectColumnAliases(upstreamDatasetIds, existingDatasetId);
        List<DatasetColumnRequest> list = new ArrayList<>();
        int pos = 0;
        for (ColumnSchema col : columns) {
            DatasetColumnRequest c = new DatasetColumnRequest();
            c.setColumnName(col.getName());
            c.setColumnType(col.getType());
            String alias = resolveAlias(col.getName(), aliasByPhysical);
            if (StringUtils.hasText(alias) && !alias.equals(col.getName())) {
                c.setColumnAlias(alias);
            }
            c.setOrdinalPos(pos++);
            list.add(c);
        }
        return list;
    }

    private Map<String, String> collectColumnAliases(List<Long> upstreamDatasetIds, Long existingDatasetId) {
        Map<String, String> map = new LinkedHashMap<>();
        if (existingDatasetId != null) {
            for (DsDatasetColumn col : datasetService.listColumns(existingDatasetId)) {
                putAlias(map, col);
            }
        }
        if (upstreamDatasetIds != null) {
            for (Long datasetId : upstreamDatasetIds) {
                for (DsDatasetColumn col : datasetService.listColumns(datasetId)) {
                    putAliasIfAbsent(map, col);
                }
            }
        }
        return map;
    }

    private static void putAlias(Map<String, String> map, DsDatasetColumn col) {
        if (!StringUtils.hasText(col.getColumnName()) || !StringUtils.hasText(col.getColumnAlias())) {
            return;
        }
        map.put(col.getColumnName().toLowerCase(Locale.ROOT), col.getColumnAlias().trim());
    }

    private static void putAliasIfAbsent(Map<String, String> map, DsDatasetColumn col) {
        if (!StringUtils.hasText(col.getColumnName()) || !StringUtils.hasText(col.getColumnAlias())) {
            return;
        }
        map.putIfAbsent(col.getColumnName().toLowerCase(Locale.ROOT), col.getColumnAlias().trim());
    }

    private static String resolveAlias(String physicalName, Map<String, String> aliasByPhysical) {
        if (!StringUtils.hasText(physicalName)) {
            return null;
        }
        return aliasByPhysical.get(physicalName.toLowerCase(Locale.ROOT));
    }
}