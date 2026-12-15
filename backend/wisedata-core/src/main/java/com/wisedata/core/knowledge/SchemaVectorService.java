package com.wisedata.core.knowledge;

import com.wisedata.common.enums.VectorType;
import com.wisedata.core.dataset.DatasetService;
import com.wisedata.core.datasource.DataSourceConnector;
import com.wisedata.core.datasource.DataSourceConnectorFactory;
import com.wisedata.core.datasource.model.ColumnSchema;
import com.wisedata.core.datasource.model.TableSchema;
import com.wisedata.common.context.ProjectContextHolder;
import com.wisedata.core.entity.DsDataset;
import com.wisedata.core.entity.DsDatasetColumn;
import lombok.RequiredArgsConstructor;
import org.springframework.ai.document.Document;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 表结构 Schema 向量索引与检索服务。
 */
@Service
@RequiredArgsConstructor
public class SchemaVectorService {

    public static final String SOURCE_DATASET = "DATASET";
    public static final String SOURCE_ETL_NODE = "ETL_NODE";

    private final DatasetService datasetService;
    private final DataSourceConnectorFactory connectorFactory;
    private final AgentVectorStoreService vectorStoreService;
    private final ObjectProvider<KnowledgeChunkStore> knowledgeChunkStore;

    /**
     * 重建数据集的表与字段向量索引。
     *
     * @param datasetId 数据集 ID
     */
    public void reindexDataset(Long datasetId) {
        DsDataset dataset = datasetService.getById(datasetId);
        List<DsDatasetColumn> columns = datasetService.listColumns(datasetId);
        deleteDatasetVectors(datasetId, columns.stream().map(DsDatasetColumn::getColumnName).toList());

        Map<String, Object> tableMeta = datasetTableMeta(datasetId, dataset.getStorageRef());
        String tableContent = "表:" + dataset.getName() + " (" + dataset.getCode() + ")"
                + " 物理表:" + dataset.getStorageRef() + "\n字段:"
                + columns.stream().map(this::formatColumnLabel).reduce((a, b) -> a + "," + b).orElse("");
        vectorStoreService.upsert(new Document(tableContent, tableMeta));
        knowledgeChunkStore.ifAvailable(store -> store.upsertChunk(
                VectorType.TABLE_SCHEMA.name(), SOURCE_DATASET, datasetId, 0, tableContent, tableMeta));

        for (int i = 0; i < columns.size(); i++) {
            DsDatasetColumn col = columns.get(i);
            Map<String, Object> colMeta = datasetColumnMeta(datasetId, dataset.getStorageRef(), col.getColumnName());
            String colContent = "表:" + dataset.getName() + " (" + dataset.getCode() + ")"
                    + " 物理表:" + dataset.getStorageRef()
                    + " 字段:" + col.getColumnName()
                    + (StringUtils.hasText(col.getColumnAlias()) ? " 别名:" + col.getColumnAlias() : "")
                    + " 类型:" + col.getColumnType()
                    + (col.getColumnComment() != null ? " 注释:" + col.getColumnComment() : "");
            vectorStoreService.upsert(new Document(colContent, colMeta));
            final int chunkNo = i + 1;
            knowledgeChunkStore.ifAvailable(store -> store.upsertChunk(
                    VectorType.COLUMN.name(), SOURCE_DATASET, datasetId, chunkNo, colContent, colMeta));
        }
    }

    private String formatColumnLabel(DsDatasetColumn col) {
        if (StringUtils.hasText(col.getColumnAlias()) && !col.getColumnAlias().equals(col.getColumnName())) {
            return col.getColumnAlias() + "(" + col.getColumnName() + ")";
        }
        return col.getColumnName();
    }

    /**
     * 从外部数据源读取 schema 并重建向量索引。
     *
     * @param datasourceId 数据源 ID
     * @param tableName    源表名
     * @param datasetId    关联数据集 ID
     */
    public void reindexFromDatasource(Long datasourceId, String tableName, Long datasetId) {
        DataSourceConnector connector = connectorFactory.create(datasourceId);
        TableSchema schema = connector.readSchema(tableName);
        deleteDatasetVectors(datasetId, schema.getColumns().stream().map(ColumnSchema::getName).toList());

        Map<String, Object> tableMeta = datasetTableMeta(datasetId, tableName);
        vectorStoreService.upsert(new Document("表:" + tableName, tableMeta));
        schema.getColumns().forEach(c -> {
            Map<String, Object> colMeta = datasetColumnMeta(datasetId, tableName, c.getName());
            vectorStoreService.upsert(new Document(
                    "表:" + tableName + " 字段:" + c.getName() + " 类型:" + c.getType(), colMeta));
        });
    }

    /**
     * 为 ETL 节点输出表建立向量索引。
     *
     * @param flowId         流程 ID
     * @param jobRunId       作业运行 ID
     * @param nodeId         节点 ID
     * @param nodeKey        节点标识
     * @param warehouseTable 数仓物理表名
     * @param columns        列定义列表
     */
    public void reindexEtlNode(long flowId, long jobRunId, long nodeId, String nodeKey,
                               String warehouseTable, List<ColumnSchema> columns) {
        List<String> columnNames = columns.stream().map(ColumnSchema::getName).toList();
        deleteEtlNodeVectors(flowId, jobRunId, nodeId, columnNames);

        Map<String, Object> tableMeta = etlNodeTableMeta(flowId, jobRunId, nodeId, nodeKey, warehouseTable);
        String tableContent = "ETL节点:" + nodeKey
                + " 物理表:" + warehouseTable
                + "\n字段:" + String.join(",", columnNames);
        vectorStoreService.upsert(new Document(tableContent, tableMeta));

        for (ColumnSchema col : columns) {
            Map<String, Object> colMeta = etlNodeColumnMeta(flowId, jobRunId, nodeId, nodeKey, warehouseTable, col.getName());
            String colContent = "ETL节点:" + nodeKey
                    + " 物理表:" + warehouseTable
                    + " 字段:" + col.getName()
                    + " 类型:" + col.getType()
                    + (StringUtils.hasText(col.getComment()) ? " 注释:" + col.getComment() : "");
            vectorStoreService.upsert(new Document(colContent, colMeta));
        }
    }

    /**
     * 相似度检索表与字段 schema。
     *
     * @param query 查询文本
     * @param topK  返回条数上限
     * @return 匹配的文档列表
     */
    public List<Document> search(String query, int topK) {
        return search(query, topK, null);
    }

    /**
     * 相似度检索 schema，可按数据集优先排序。
     *
     * @param query     查询文本
     * @param topK      返回条数上限
     * @param datasetId 优先匹配的数据集 ID，可为 null
     * @return 匹配的文档列表
     */
    public List<Document> search(String query, int topK, Long datasetId) {
        int perType = Math.max(topK, 3);
        List<Document> tableResults = vectorStoreService.similaritySearch(
                query, perType, Map.of("vectorType", VectorType.TABLE_SCHEMA.name()));
        List<Document> columnResults = vectorStoreService.similaritySearch(
                query, perType, Map.of("vectorType", VectorType.COLUMN.name()));

        Set<String> seen = new LinkedHashSet<>();
        List<Document> merged = new ArrayList<>();
        appendUnique(merged, seen, tableResults);
        appendUnique(merged, seen, columnResults);

        if (datasetId != null) {
            merged.sort((a, b) -> Integer.compare(scoreDatasetMatch(b, datasetId), scoreDatasetMatch(a, datasetId)));
        }
        return merged.stream().limit(topK).toList();
    }

    /**
     * 去重追加文档到目标列表。
     *
     * @param target 目标列表
     * @param seen   已见文档键集合
     * @param docs   待追加文档
     */
    private void appendUnique(List<Document> target, Set<String> seen, List<Document> docs) {
        for (Document doc : docs) {
            String key = doc.getText() + "|" + doc.getMetadata();
            if (seen.add(key)) {
                target.add(doc);
            }
        }
    }

    /**
     * 计算文档与数据集的匹配得分。
     *
     * @param doc       向量文档
     * @param datasetId 目标数据集 ID
     * @return 数据集精确匹配为 2，有表名为 1，否则为 0
     */
    private int scoreDatasetMatch(Document doc, Long datasetId) {
        Object value = doc.getMetadata().get("datasetId");
        if (value instanceof Number number && number.longValue() == datasetId) {
            return 2;
        }
        Object tableName = doc.getMetadata().get("tableName");
        return tableName != null ? 1 : 0;
    }

    /**
     * 清除数据集在向量库中的 Schema 索引（删除数据集前调用）。
     *
     * @param datasetId 数据集 ID
     */
    public void purgeDataset(Long datasetId) {
        List<DsDatasetColumn> columns = datasetService.listColumns(datasetId);
        deleteDatasetVectors(datasetId, columns.stream().map(DsDatasetColumn::getColumnName).toList());
    }

    /**
     * 删除数据集相关的表与字段向量。
     *
     * @param datasetId   数据集 ID
     * @param columnNames 字段名列表
     */
    private void deleteDatasetVectors(Long datasetId, List<String> columnNames) {
        Map<String, Object> tableMeta = new LinkedHashMap<>();
        tableMeta.put("vectorType", VectorType.TABLE_SCHEMA.name());
        tableMeta.put("sourceType", SOURCE_DATASET);
        tableMeta.put("datasetId", datasetId);
        vectorStoreService.deleteByMetadata(tableMeta);

        for (String columnName : columnNames) {
            vectorStoreService.deleteByMetadata(datasetColumnMeta(datasetId, null, columnName));
        }
    }

    /**
     * 删除 ETL 节点相关的表与字段向量。
     *
     * @param flowId      流程 ID
     * @param jobRunId    作业运行 ID
     * @param nodeId      节点 ID
     * @param columnNames 字段名列表
     */
    private void deleteEtlNodeVectors(long flowId, long jobRunId, long nodeId, List<String> columnNames) {
        vectorStoreService.deleteByMetadata(etlNodeTableMeta(flowId, jobRunId, nodeId, null, null));
        for (String columnName : columnNames) {
            vectorStoreService.deleteByMetadata(
                    etlNodeColumnMeta(flowId, jobRunId, nodeId, null, null, columnName));
        }
    }

    /**
     * 构建数据集表级向量元数据。
     *
     * @param datasetId 数据集 ID
     * @param tableName 物理表名，可为 null
     * @return 元数据 Map
     */
    private Map<String, Object> datasetTableMeta(Long datasetId, String tableName) {
        Map<String, Object> meta = new HashMap<>();
        meta.put("vectorType", VectorType.TABLE_SCHEMA.name());
        meta.put("sourceType", SOURCE_DATASET);
        meta.put("datasetId", datasetId);
        meta.put("projectId", ProjectContextHolder.requireProjectId());
        meta.put("layer", datasetService.getById(datasetId).getLayer());
        if (tableName != null) {
            meta.put("tableName", tableName);
        }
        return meta;
    }

    /**
     * 构建数据集字段级向量元数据。
     *
     * @param datasetId  数据集 ID
     * @param tableName  物理表名，可为 null
     * @param columnName 字段名
     * @return 元数据 Map
     */
    private Map<String, Object> datasetColumnMeta(Long datasetId, String tableName, String columnName) {
        Map<String, Object> meta = new HashMap<>();
        meta.put("vectorType", VectorType.COLUMN.name());
        meta.put("sourceType", SOURCE_DATASET);
        meta.put("datasetId", datasetId);
        if (tableName != null) {
            meta.put("tableName", tableName);
        }
        meta.put("columnName", columnName);
        return meta;
    }

    /**
     * 构建 ETL 节点表级向量元数据。
     *
     * @param flowId          流程 ID
     * @param jobRunId        作业运行 ID
     * @param nodeId          节点 ID
     * @param nodeKey         节点标识，可为 null
     * @param warehouseTable  数仓表名，可为 null
     * @return 元数据 Map
     */
    private Map<String, Object> etlNodeTableMeta(long flowId, long jobRunId, long nodeId,
                                                 String nodeKey, String warehouseTable) {
        Map<String, Object> meta = new LinkedHashMap<>();
        meta.put("vectorType", VectorType.TABLE_SCHEMA.name());
        meta.put("sourceType", SOURCE_ETL_NODE);
        meta.put("flowId", flowId);
        meta.put("jobRunId", jobRunId);
        meta.put("nodeId", nodeId);
        if (nodeKey != null) {
            meta.put("nodeKey", nodeKey);
        }
        if (warehouseTable != null) {
            meta.put("tableName", warehouseTable);
        }
        return meta;
    }

    /**
     * 构建 ETL 节点字段级向量元数据。
     *
     * @param flowId          流程 ID
     * @param jobRunId        作业运行 ID
     * @param nodeId          节点 ID
     * @param nodeKey         节点标识，可为 null
     * @param warehouseTable  数仓表名，可为 null
     * @param columnName      字段名
     * @return 元数据 Map
     */
    private Map<String, Object> etlNodeColumnMeta(long flowId, long jobRunId, long nodeId,
                                                  String nodeKey, String warehouseTable, String columnName) {
        Map<String, Object> meta = new LinkedHashMap<>();
        meta.put("vectorType", VectorType.COLUMN.name());
        meta.put("sourceType", SOURCE_ETL_NODE);
        meta.put("flowId", flowId);
        meta.put("jobRunId", jobRunId);
        meta.put("nodeId", nodeId);
        if (nodeKey != null) {
            meta.put("nodeKey", nodeKey);
        }
        if (warehouseTable != null) {
            meta.put("tableName", warehouseTable);
        }
        meta.put("columnName", columnName);
        return meta;
    }
}
