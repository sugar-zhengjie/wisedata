package com.dataagent.etl.store;

import com.dataagent.core.datasource.model.ColumnSchema;
import com.dataagent.core.datasource.model.QueryResult;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Collectors;

@Component
public class NodeTempDatasetStore {

    private final Map<String, TempDataset> store = new ConcurrentHashMap<>();

    /**
     * 构建节点临时数据集的存储键。
     *
     * @param jobRunId 作业运行 ID
     * @param nodeId   节点 ID
     * @return 格式为 jobRunId:nodeId 的存储键
     */
    public String buildKey(Long jobRunId, Long nodeId) {
        return jobRunId + ":" + nodeId;
    }

    /**
     * 保存临时数据集到内存存储。
     *
     * @param key     存储键
     * @param columns 列 schema 列表
     * @param rows    行数据列表
     */
    public void save(String key, List<ColumnSchema> columns, List<Map<String, Object>> rows) {
        store.put(key, TempDataset.builder().columns(columns).rows(new ArrayList<>(rows)).build());
    }

    /**
     * 按存储键获取临时数据集。
     *
     * @param key 存储键
     * @return 临时数据集，不存在时返回 null
     */
    public TempDataset get(String key) {
        return store.get(key);
    }

    /**
     * 将临时数据集转换为查询结果，支持行数限制。
     *
     * @param key   存储键
     * @param limit 最大返回行数，null 表示不限制
     * @return 查询结果
     */
    public QueryResult toQueryResult(String key, Integer limit) {
        TempDataset ds = store.get(key);
        if (ds == null) {
            return QueryResult.builder().columns(List.of()).rows(List.of()).totalRows(0).build();
        }
        List<Map<String, Object>> rows = ds.getRows();
        if (limit != null && limit > 0 && rows.size() > limit) {
            rows = rows.subList(0, limit);
        }
        return QueryResult.builder().columns(ds.getColumns()).rows(rows).totalRows(ds.getRows().size()).build();
    }

    /**
     * 从数据集中选取指定列。
     *
     * @param key     存储键
     * @param columns 要选取的列名列表
     * @return 仅含指定列的行数据列表
     */
    public List<Map<String, Object>> selectColumns(String key, List<String> columns) {
        TempDataset ds = require(key);
        return ds.getRows().stream().map(row -> {
            Map<String, Object> filtered = new LinkedHashMap<>();
            for (String col : columns) {
                filtered.put(col, row.get(col));
            }
            return filtered;
        }).collect(Collectors.toList());
    }

    /**
     * 按列条件过滤行数据。
     *
     * @param key      存储键
     * @param column   过滤列名
     * @param operator 比较运算符（eq/ne/contains）
     * @param value    比较值
     * @return 过滤后的行数据列表
     */
    public List<Map<String, Object>> filterRows(String key, String column, String operator, String value) {
        TempDataset ds = require(key);
        return ds.getRows().stream().filter(row -> match(row.get(column), operator, value)).collect(Collectors.toList());
    }

    /**
     * 按指定列组合去重。
     *
     * @param key     存储键
     * @param columns 去重依据的列名列表
     * @return 去重后的行数据列表
     */
    public List<Map<String, Object>> deduplicate(String key, List<String> columns) {
        TempDataset ds = require(key);
        Map<String, Map<String, Object>> unique = new LinkedHashMap<>();
        for (Map<String, Object> row : ds.getRows()) {
            String composite = columns.stream().map(c -> String.valueOf(row.get(c))).collect(Collectors.joining("|"));
            unique.putIfAbsent(composite, row);
        }
        return new ArrayList<>(unique.values());
    }

    /**
     * 替换指定列中匹配的值。
     *
     * @param key    存储键
     * @param column 目标列名
     * @param from   原值
     * @param to     新值
     * @return 替换后的行数据列表
     */
    public List<Map<String, Object>> replaceValues(String key, String column, String from, String to) {
        TempDataset ds = require(key);
        List<Map<String, Object>> result = new ArrayList<>();
        for (Map<String, Object> row : ds.getRows()) {
            Map<String, Object> copy = new LinkedHashMap<>(row);
            Object val = copy.get(column);
            if (val != null && String.valueOf(val).equals(from)) {
                copy.put(column, to);
            }
            result.add(copy);
        }
        return result;
    }

    /**
     * 用指定值填充列中的 null 值。
     *
     * @param key       存储键
     * @param column    目标列名
     * @param fillValue 填充值
     * @return 填充后的行数据列表
     */
    public List<Map<String, Object>> fillNull(String key, String column, String fillValue) {
        TempDataset ds = require(key);
        List<Map<String, Object>> result = new ArrayList<>();
        for (Map<String, Object> row : ds.getRows()) {
            Map<String, Object> copy = new LinkedHashMap<>(row);
            if (copy.get(column) == null) {
                copy.put(column, fillValue);
            }
            result.add(copy);
        }
        return result;
    }

    /**
     * 清除指定作业运行下的所有临时数据集。
     *
     * @param jobRunId 作业运行 ID
     */
    public void clearRun(Long jobRunId) {
        store.keySet().removeIf(k -> k.startsWith(jobRunId + ":"));
    }

    /**
     * 列出指定作业运行下的所有存储键。
     *
     * @param jobRunId 作业运行 ID
     * @return 排序后的存储键列表
     */
    public List<String> listKeysForJob(Long jobRunId) {
        String prefix = jobRunId + ":";
        return store.keySet().stream()
                .filter(k -> k.startsWith(prefix))
                .sorted()
                .toList();
    }

    /**
     * 获取指定作业运行下的所有临时数据集。
     *
     * @param jobRunId 作业运行 ID
     * @return 存储键到临时数据集的映射
     */
    public Map<String, TempDataset> listDatasetsForJob(Long jobRunId) {
        Map<String, TempDataset> result = new LinkedHashMap<>();
        for (String key : listKeysForJob(jobRunId)) {
            TempDataset dataset = store.get(key);
            if (dataset != null) {
                result.put(key, dataset);
            }
        }
        return result;
    }

    /**
     * 获取临时数据集，不存在时抛出异常。
     *
     * @param key 存储键
     * @return 临时数据集
     */
    private TempDataset require(String key) {
        TempDataset ds = store.get(key);
        if (ds == null) {
            throw new IllegalStateException("temp dataset not found: " + key);
        }
        return ds;
    }

    /**
     * 判断实际值是否满足指定运算符的比较条件。
     *
     * @param actual   实际值
     * @param operator 比较运算符
     * @param expected 期望值
     * @return 匹配则返回 true
     */
    private boolean match(Object actual, String operator, String expected) {
        String s = actual == null ? "" : String.valueOf(actual);
        return switch (operator) {
            case "eq" -> s.equals(expected);
            case "ne" -> !s.equals(expected);
            case "contains" -> s.contains(expected);
            default -> s.equals(expected);
        };
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class TempDataset {
        private List<ColumnSchema> columns;
        private List<Map<String, Object>> rows;
    }
}
