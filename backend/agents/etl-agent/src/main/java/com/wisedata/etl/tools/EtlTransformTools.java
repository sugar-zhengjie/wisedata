package com.wisedata.etl.tools;

import com.wisedata.common.exception.BizException;
import com.wisedata.core.datasource.model.ColumnSchema;
import com.wisedata.core.datasource.model.QueryResult;
import com.wisedata.etl.python.PythonExecutor;
import com.wisedata.etl.store.NodeTempDatasetStore;
import com.wisedata.etl.transform.EtlDatasetTransforms;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.context.annotation.Scope;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

@Component
@Scope("prototype")
@RequiredArgsConstructor
public class EtlTransformTools {

    private final NodeTempDatasetStore store;
    private final PythonExecutor pythonExecutor;
    private final ObjectMapper objectMapper;

    @Getter
    private String currentKey;

    private String jobRunId;

    /**
     * 绑定当前作业上下文与主输入存储键。
     *
     * @param storageKey 主输入临时数据集存储键
     */
    public void bindContext(String storageKey) {
        this.currentKey = storageKey;
        this.jobRunId = extractJobRunId(storageKey);
    }

    /**
     * 从存储键中提取作业运行 ID 前缀。
     *
     * @param storageKey 存储键
     * @return 作业运行 ID 字符串，格式无效时返回 null
     */
    private String extractJobRunId(String storageKey) {
        if (storageKey == null || !storageKey.contains(":")) {
            return null;
        }
        return storageKey.substring(0, storageKey.indexOf(':'));
    }

    /**
     * 校验其他存储键是否属于同一作业运行。
     *
     * @param otherStorageKey 待访问的存储键
     */
    private void assertSameJob(String otherStorageKey) {
        if (jobRunId == null || otherStorageKey == null || !otherStorageKey.startsWith(jobRunId + ":")) {
            throw new BizException("cannot access temp dataset from another job run");
        }
    }

    /**
     * 选取指定列并写回当前数据集。
     *
     * @param columnsCsv 逗号分隔的列名
     * @return 操作结果 JSON
     */
    @Tool(description = "Select specific columns from dataset")
    public String selectColumns(String columnsCsv) {
        List<String> columns = Arrays.stream(columnsCsv.split(",")).map(String::trim).toList();
        List<Map<String, Object>> rows = store.selectColumns(currentKey, columns);
        List<ColumnSchema> schema = columns.stream()
                .map(c -> ColumnSchema.builder().name(c).type("STRING").nullable(true).build())
                .toList();
        store.save(currentKey, schema, rows);
        return resultJson(schema, rows);
    }

    /**
     * 按列条件过滤行并写回当前数据集。
     *
     * @param column   过滤列名
     * @param operator 比较运算符
     * @param value    比较值
     * @return 操作结果 JSON
     */
    @Tool(description = "Filter rows by column condition")
    public String filterRows(String column, String operator, String value) {
        List<Map<String, Object>> rows = store.filterRows(currentKey, column, operator, value);
        NodeTempDatasetStore.TempDataset ds = store.get(currentKey);
        store.save(currentKey, ds.getColumns(), rows);
        return resultJson(ds.getColumns(), rows);
    }

    /**
     * 按指定列组合去重并写回当前数据集。
     *
     * @param columnsCsv 逗号分隔的去重列名
     * @return 操作结果 JSON
     */
    @Tool(description = "Remove duplicate rows by columns")
    public String deduplicate(String columnsCsv) {
        List<String> columns = Arrays.stream(columnsCsv.split(",")).map(String::trim).toList();
        List<Map<String, Object>> rows = store.deduplicate(currentKey, columns);
        NodeTempDatasetStore.TempDataset ds = store.get(currentKey);
        store.save(currentKey, ds.getColumns(), rows);
        return resultJson(ds.getColumns(), rows);
    }

    /**
     * 替换指定列中的匹配值并写回当前数据集。
     *
     * @param column 目标列名
     * @param from   原值
     * @param to     新值
     * @return 操作结果 JSON
     */
    @Tool(description = "Replace column values")
    public String replaceValues(String column, String from, String to) {
        List<Map<String, Object>> rows = store.replaceValues(currentKey, column, from, to);
        NodeTempDatasetStore.TempDataset ds = store.get(currentKey);
        store.save(currentKey, ds.getColumns(), rows);
        return resultJson(ds.getColumns(), rows);
    }

    /**
     * 填充指定列中的 null 值并写回当前数据集。
     *
     * @param column    目标列名
     * @param fillValue 填充值
     * @return 操作结果 JSON
     */
    @Tool(description = "Fill null values in column")
    public String fillNull(String column, String fillValue) {
        List<Map<String, Object>> rows = store.fillNull(currentKey, column, fillValue);
        NodeTempDatasetStore.TempDataset ds = store.get(currentKey);
        store.save(currentKey, ds.getColumns(), rows);
        return resultJson(ds.getColumns(), rows);
    }

    /**
     * 添加计算列并写回当前数据集。
     *
     * @param columnName 新列名
     * @param expression 表达式，支持 {列名} 占位符
     * @return 操作结果 JSON
     */
    @Tool(description = "Add computed column using expression")
    public String addComputedColumn(String columnName, String expression) {
        NodeTempDatasetStore.TempDataset ds = store.get(currentKey);
        List<ColumnSchema> columns = new ArrayList<>(ds.getColumns());
        columns.add(ColumnSchema.builder().name(columnName).type("STRING").nullable(true).build());
        List<Map<String, Object>> rows = new ArrayList<>();
        for (Map<String, Object> row : ds.getRows()) {
            Map<String, Object> copy = new LinkedHashMap<>(row);
            copy.put(columnName, evalSimpleExpression(expression, row));
            rows.add(copy);
        }
        store.save(currentKey, columns, rows);
        return resultJson(columns, rows);
    }

    /**
     * 合并多列为一列并写回当前数据集。
     *
     * @param newColumn  新列名
     * @param columnsCsv 逗号分隔的源列名
     * @param separator  拼接分隔符
     * @return 操作结果 JSON
     */
    @Tool(description = "Merge multiple columns into one")
    public String mergeColumns(String newColumn, String columnsCsv, String separator) {
        List<String> cols = Arrays.stream(columnsCsv.split(",")).map(String::trim).toList();
        NodeTempDatasetStore.TempDataset ds = store.get(currentKey);
        List<ColumnSchema> columns = new ArrayList<>(ds.getColumns());
        columns.add(ColumnSchema.builder().name(newColumn).type("STRING").nullable(true).build());
        List<Map<String, Object>> rows = new ArrayList<>();
        for (Map<String, Object> row : ds.getRows()) {
            Map<String, Object> copy = new LinkedHashMap<>(row);
            copy.put(newColumn, cols.stream().map(c -> String.valueOf(row.get(c))).collect(Collectors.joining(separator)));
            rows.add(copy);
        }
        store.save(currentKey, columns, rows);
        return resultJson(columns, rows);
    }

    /**
     * 按列分组并聚合，写回当前数据集。
     *
     * @param groupByCsv 逗号分隔的分组列名
     * @param aggColumn  聚合目标列名
     * @param aggFunc    聚合函数（COUNT/SUM/AVG/MAX）
     * @return 操作结果 JSON
     */
    @Tool(description = "Group by columns and aggregate")
    public String groupAggregate(String groupByCsv, String aggColumn, String aggFunc) {
        List<String> groupCols = Arrays.stream(groupByCsv.split(",")).map(String::trim).toList();
        NodeTempDatasetStore.TempDataset ds = store.get(currentKey);
        Map<String, List<Map<String, Object>>> grouped = ds.getRows().stream().collect(Collectors.groupingBy(r ->
                groupCols.stream().map(c -> String.valueOf(r.get(c))).collect(Collectors.joining("|"))));
        List<Map<String, Object>> rows = new ArrayList<>();
        for (List<Map<String, Object>> group : grouped.values()) {
            Map<String, Object> agg = new LinkedHashMap<>();
            for (String gc : groupCols) {
                agg.put(gc, group.getFirst().get(gc));
            }
            agg.put(aggColumn + "_" + aggFunc.toLowerCase(), aggregate(group, aggColumn, aggFunc));
            rows.add(agg);
        }
        List<ColumnSchema> schema = new ArrayList<>();
        groupCols.forEach(c -> schema.add(ColumnSchema.builder().name(c).type("STRING").nullable(true).build()));
        schema.add(ColumnSchema.builder().name(aggColumn + "_" + aggFunc.toLowerCase()).type("NUMBER").nullable(true).build());
        store.save(currentKey, schema, rows);
        return resultJson(schema, rows);
    }

    /**
     * 与另一临时数据集做行合并（UNION）。
     *
     * @param otherStorageKey 另一数据集的存储键
     * @return 操作结果 JSON
     */
    @Tool(description = "Union rows with another temp dataset")
    public String unionRows(String otherStorageKey) {
        assertSameJob(otherStorageKey);
        NodeTempDatasetStore.TempDataset left = store.get(currentKey);
        NodeTempDatasetStore.TempDataset right = store.get(otherStorageKey);
        List<Map<String, Object>> rows = new ArrayList<>(left.getRows());
        rows.addAll(right.getRows());
        store.save(currentKey, left.getColumns(), rows);
        return resultJson(left.getColumns(), rows);
    }

    /**
     * 与另一临时数据集做关联（JOIN）。
     *
     * @param otherStorageKey 右表存储键
     * @param leftKey         左表关联键列名
     * @param rightKey        右表关联键列名
     * @param joinType        关联类型（如 left）
     * @return 操作结果 JSON
     */
    @Tool(description = "Join with another temp dataset")
    public String joinDatasets(String otherStorageKey, String leftKey, String rightKey, String joinType) {
        assertSameJob(otherStorageKey);
        NodeTempDatasetStore.TempDataset left = store.get(currentKey);
        NodeTempDatasetStore.TempDataset right = store.get(otherStorageKey);
        List<Map<String, Object>> rows = new ArrayList<>();
        boolean leftJoin = "left".equalsIgnoreCase(joinType);
        for (Map<String, Object> l : left.getRows()) {
            boolean matched = false;
            for (Map<String, Object> r : right.getRows()) {
                if (String.valueOf(l.get(leftKey)).equals(String.valueOf(r.get(rightKey)))) {
                    matched = true;
                    Map<String, Object> joined = new LinkedHashMap<>(l);
                    r.forEach((k, v) -> joined.put("r_" + k, v));
                    rows.add(joined);
                }
            }
            if (!matched && leftJoin) {
                rows.add(new LinkedHashMap<>(l));
            }
        }
        List<ColumnSchema> schema = new ArrayList<>(left.getColumns());
        right.getColumns().forEach(c -> schema.add(ColumnSchema.builder().name("r_" + c.getName()).type(c.getType()).nullable(true).build()));
        store.save(currentKey, schema, rows);
        return resultJson(schema, rows);
    }

    /**
     * 执行 Python 脚本处理当前数据集（MVP 阶段为 mock）。
     *
     * @param code Python 脚本代码
     * @return 操作结果 JSON
     */
    @Tool(description = "Execute Python code on dataset (mock in MVP)")
    public String pythonProcess(String code) {
        NodeTempDatasetStore.TempDataset ds = store.get(currentKey);
        List<String> cols = ds.getColumns().stream().map(ColumnSchema::getName).toList();
        List<Map<String, Object>> rows = pythonExecutor.execute(code, ds.getRows(), cols);
        store.save(currentKey, ds.getColumns(), rows);
        return resultJson(ds.getColumns(), rows);
    }

    /**
     * 预览当前数据集的样本行。
     *
     * @param limit 最大返回行数
     * @return 操作结果 JSON
     */
    @Tool(description = "Pivot long to wide: rowKeysCsv, pivotColumn, valueColumn, aggFunc (SUM/COUNT/AVG/MAX/MIN/FIRST)")
    public String pivotRowsToColumns(String rowKeysCsv, String pivotColumn, String valueColumn, String aggFunc) {
        List<String> rowKeys = Arrays.stream(rowKeysCsv.split(",")).map(String::trim).filter(s -> !s.isEmpty()).toList();
        NodeTempDatasetStore.TempDataset ds = store.get(currentKey);
        EtlDatasetTransforms.TransformResult result = EtlDatasetTransforms.pivotRowsToColumns(
                ds.getColumns(), ds.getRows(), rowKeys, pivotColumn, valueColumn, aggFunc);
        store.save(currentKey, result.columns(), result.rows());
        return resultJson(result.columns(), result.rows());
    }

    @Tool(description = "Unpivot wide to long: idColumnsCsv, valueColumnsCsv, attributeColumn name, valueColumn name")
    public String unpivotColumnsToRows(String idColumnsCsv, String valueColumnsCsv, String attributeColumn, String valueColumn) {
        List<String> ids = Arrays.stream(idColumnsCsv.split(",")).map(String::trim).filter(s -> !s.isEmpty()).toList();
        List<String> vals = Arrays.stream(valueColumnsCsv.split(",")).map(String::trim).filter(s -> !s.isEmpty()).toList();
        NodeTempDatasetStore.TempDataset ds = store.get(currentKey);
        EtlDatasetTransforms.TransformResult result = EtlDatasetTransforms.unpivotColumnsToRows(
                ds.getColumns(), ds.getRows(), ids, vals, attributeColumn, valueColumn);
        store.save(currentKey, result.columns(), result.rows());
        return resultJson(result.columns(), result.rows());
    }

    @Tool(description = "Sort rows: ordersCsv like col:ASC,col2:DESC")
    public String sortRows(String ordersCsv) {
        List<EtlDatasetTransforms.SortKey> keys = new ArrayList<>();
        for (String part : ordersCsv.split(",")) {
            String[] seg = part.trim().split(":", 2);
            if (seg.length == 0 || seg[0].isBlank()) {
                continue;
            }
            boolean desc = seg.length > 1 && "DESC".equalsIgnoreCase(seg[1].trim());
            keys.add(new EtlDatasetTransforms.SortKey(seg[0].trim(), desc));
        }
        NodeTempDatasetStore.TempDataset ds = store.get(currentKey);
        EtlDatasetTransforms.TransformResult result = EtlDatasetTransforms.sortRows(ds.getColumns(), ds.getRows(), keys);
        store.save(currentKey, result.columns(), result.rows());
        return resultJson(result.columns(), result.rows());
    }

    @Tool(description = "Transpose matrix: optional headerColumn for dynamic column titles, or empty for row_1,row_2,...")
    public String matrixTranspose(String headerColumn) {
        NodeTempDatasetStore.TempDataset ds = store.get(currentKey);
        String header = headerColumn == null || headerColumn.isBlank() ? null : headerColumn.trim();
        EtlDatasetTransforms.TransformResult result = EtlDatasetTransforms.matrixTranspose(
                ds.getColumns(), ds.getRows(), header);
        store.save(currentKey, result.columns(), result.rows());
        return resultJson(result.columns(), result.rows());
    }

    @Tool(description = "Preview sample rows from current dataset")
    public String previewSample(int limit) {
        QueryResult result = store.toQueryResult(currentKey, limit);
        return resultJson(result.getColumns(), result.getRows());
    }

    /**
     * 列出当前作业运行下所有可用临时数据集。
     *
     * @return 数据集元信息 JSON 数组
     */
    @Tool(description = "List all temp datasets in current job run with storageKey, columns and row count")
    public String listAvailableDatasets() {
        if (jobRunId == null) {
            throw new BizException("job context not bound");
        }
        Long runId = Long.valueOf(jobRunId);
        Map<String, NodeTempDatasetStore.TempDataset> datasets = store.listDatasetsForJob(runId);
        List<Map<String, Object>> payload = new ArrayList<>();
        for (Map.Entry<String, NodeTempDatasetStore.TempDataset> entry : datasets.entrySet()) {
            NodeTempDatasetStore.TempDataset ds = entry.getValue();
            payload.add(Map.of(
                    "storageKey", entry.getKey(),
                    "primary", entry.getKey().equals(currentKey),
                    "columns", ds.getColumns().stream().map(ColumnSchema::getName).toList(),
                    "rowCount", ds.getRows().size()
            ));
        }
        try {
            return objectMapper.writeValueAsString(payload);
        } catch (JsonProcessingException e) {
            return "[]";
        }
    }

    /**
     * 对分组数据执行聚合计算。
     *
     * @param group  分组内的行列表
     * @param column 聚合目标列名
     * @param func   聚合函数名
     * @return 聚合结果
     */
    private Object aggregate(List<Map<String, Object>> group, String column, String func) {
        return switch (func.toUpperCase()) {
            case "COUNT" -> group.size();
            case "SUM" -> group.stream().mapToDouble(r -> toDouble(r.get(column))).sum();
            case "AVG" -> group.stream().mapToDouble(r -> toDouble(r.get(column))).average().orElse(0);
            case "MAX" -> group.stream().mapToDouble(r -> toDouble(r.get(column))).max().orElse(0);
            default -> group.size();
        };
    }

    /**
     * 将对象安全转换为 double 值。
     *
     * @param val 原始值
     * @return 转换后的数值，失败时返回 0
     */
    private double toDouble(Object val) {
        if (val == null) {
            return 0;
        }
        try {
            return Double.parseDouble(String.valueOf(val));
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    /**
     * 用行数据替换表达式中的 {列名} 占位符。
     *
     * @param expression 含占位符的表达式
     * @param row        当前行数据
     * @return 替换后的表达式字符串
     */
    private String evalSimpleExpression(String expression, Map<String, Object> row) {
        String result = expression;
        for (Map.Entry<String, Object> entry : row.entrySet()) {
            result = result.replace("{" + entry.getKey() + "}", String.valueOf(entry.getValue()));
        }
        return result;
    }

    /**
     * 将列与行数据序列化为工具操作结果 JSON。
     *
     * @param columns 列 schema 列表
     * @param rows    行数据列表
     * @return 含列名、行数与样本的结果 JSON
     */
    private String resultJson(List<ColumnSchema> columns, List<Map<String, Object>> rows) {
        try {
            Map<String, Object> payload = Map.of(
                    "columns", columns.stream().map(ColumnSchema::getName).toList(),
                    "rowCount", rows.size(),
                    "sample", rows.stream().limit(5).toList()
            );
            return objectMapper.writeValueAsString(payload);
        } catch (JsonProcessingException e) {
            return "{\"error\":\"serialize failed\"}";
        }
    }
}
