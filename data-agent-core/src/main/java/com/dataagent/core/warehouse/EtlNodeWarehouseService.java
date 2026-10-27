package com.dataagent.core.warehouse;

import com.dataagent.core.config.EtlProperties;
import com.dataagent.core.datasource.model.ColumnSchema;
import com.dataagent.core.datasource.model.QueryResult;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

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

    /**
     * 解析 ETL 节点运行中间表名。
     *
     * @param flowId   流程 ID
     * @param jobRunId 作业运行 ID
     * @param nodeId   节点 ID
     * @return 物理表名
     */
    public String resolveNodeTableName(long flowId, long jobRunId, long nodeId) {
        return WarehouseTableNaming.etlNodeRunTable(etlProperties.getTempTablePrefix(), flowId, jobRunId, nodeId);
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
        return QueryResult.builder()
                .columns(columns)
                .rows(allRows)
                .totalRows(allRows.size())
                .build();
    }
}
