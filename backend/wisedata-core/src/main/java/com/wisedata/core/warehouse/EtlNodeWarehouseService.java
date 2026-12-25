package com.wisedata.core.warehouse;

import com.wisedata.common.context.ProjectContextHolder;
import com.wisedata.core.config.EtlProperties;
import com.wisedata.core.dataset.DatasetService;
import com.wisedata.core.datasource.model.ColumnSchema;
import com.wisedata.core.datasource.model.QueryResult;
import com.wisedata.core.entity.DsDataset;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * ETL 节点数仓中间表读写服务。
 */
@Service
@RequiredArgsConstructor
public class EtlNodeWarehouseService {

    private final WarehouseDatasetService warehouseDatasetService;
    private final WarehouseConnectorProvider warehouseConnectorProvider;
    private final EtlProperties etlProperties;
    private final DatasetService datasetService;

    /**
     * 解析 ETL 节点运行中间表名。
     *
     * @param flowId   流程 ID
     * @param jobRunId 作业运行 ID
     * @param nodeId   节点 ID
     * @return 物理表名
     */
    public String resolveNodeTableName(long flowId, long jobRunId, long nodeId) {
        return WarehouseTableNaming.etlNodeRunTable(
                ProjectContextHolder.requireProjectCode(), flowId, jobRunId, nodeId);
    }

    /**
     * 将节点输出写入数仓中间表。
     *
     * @param flowId   流程 ID
     * @param jobRunId 作业运行 ID
     * @param nodeId   节点 ID
     * @param columns  列定义
     * @param rows     行数据
     * @return 写入的物理表名
     */
    public String writeNodeOutput(long flowId, long jobRunId, long nodeId,
                                  List<ColumnSchema> columns, List<Map<String, Object>> rows) {
        String tableName = resolveNodeTableName(flowId, jobRunId, nodeId);
        replaceNodeTable(tableName, columns, rows);
        return tableName;
    }

    /**
     * 解析节点应写入的数仓表：优先已登记的 ETL 数据集 storageRef（覆盖正式/上次运行），否则稳定表名。
     */
    public String resolveNodePersistTable(long flowId, long nodeId, String nodeKey) {
        if (StringUtils.hasText(nodeKey)) {
            String code = WarehouseTableNaming.etlNodeDatasetCode(flowId, nodeKey);
            DsDataset ds = datasetService.findByCode(code);
            if (ds != null && StringUtils.hasText(ds.getStorageRef())) {
                return ds.getStorageRef().trim();
            }
        }
        return WarehouseTableNaming.etlNodeCanonicalTable(
                ProjectContextHolder.requireProjectCode(), flowId, nodeId);
    }

    public String replaceNodeTable(String tableName, List<ColumnSchema> columns, List<Map<String, Object>> rows) {
        warehouseDatasetService.replaceTable(tableName, columns, rows);
        return tableName;
    }

    /**
     * 加载节点输出数据，limit 无效时加载全表。
     *
     * @param tableName 物理表名
     * @param limit     行数上限
     * @return 查询结果
     */
    public QueryResult loadNodeOutput(String tableName, int limit) {
        if (limit <= 0 || limit == Integer.MAX_VALUE) {
            return loadFull(tableName);
        }
        return warehouseDatasetService.preview(tableName, limit);
    }

    /**
     * 分页加载表的全部数据。
     *
     * @param tableName 物理表名
     * @return 全量查询结果
     */
    public QueryResult loadFull(String tableName) {
        int pageSize = warehouseConnectorProvider.getBatchSize();
        int offset = 0;
        List<Map<String, Object>> allRows = new ArrayList<>();
        List<ColumnSchema> columns = List.of();
        while (true) {
            QueryResult page = warehouseDatasetService.loadPage(tableName, pageSize, offset);
            if (offset == 0 && !page.getColumns().isEmpty()) {
                columns = page.getColumns();
            }
            if (page.getRows().isEmpty()) {
                break;
            }
            allRows.addAll(page.getRows());
            offset += pageSize;
        }
        if (columns.isEmpty()) {
            columns = new ArrayList<>(warehouseDatasetService.warehouse().readSchema(tableName).getColumns());
        }
        return QueryResult.builder()
                .columns(columns)
                .rows(allRows)
                .totalRows(allRows.size())
                .build();
    }
}
