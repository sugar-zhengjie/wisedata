package com.wisedata.core.knowledge;

import com.wisedata.core.model.AiModelRegistry;
import lombok.RequiredArgsConstructor;
import org.springframework.ai.document.Document;
import org.springframework.ai.vectorstore.SearchRequest;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.ai.vectorstore.filter.Filter;
import org.springframework.ai.vectorstore.filter.FilterExpressionBuilder;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Agent 向量存储封装，提供文档增删改与相似度检索。
 */
@Service
@RequiredArgsConstructor
public class AgentVectorStoreService {

    private static final Set<String> UPSERT_DELETE_KEYS = Set.of(
            "projectId",
            "vectorType",
            "chunkId",
            "businessTermId",
            "agentKnowledgeId",
            "agentId",
            "sourceType",
            "sourceId",
            "datasetId",
            "columnName",
            "tableName",
            "flowId",
            "jobRunId",
            "nodeId",
            "nodeKey",
            "layer");

    private final AiModelRegistry modelRegistry;

    /**
     * 获取底层向量存储实例。
     *
     * @return 向量存储
     */
    private VectorStore vectorStore() {
        return modelRegistry.getVectorStore();
    }

    /**
     * 向向量库添加文档。
     *
     * @param document 待添加文档
     */
    public void add(Document document) {
        vectorStore().add(List.of(document));
    }

    /**
     * 按元数据删除后重新插入文档（ upsert ）。
     *
     * @param document 待 upsert 的文档
     */
    public void upsert(Document document) {
        deleteByMetadata(deleteKeysForUpsert(document.getMetadata()));
        add(document);
    }

    /**
     * upsert 前删除旧向量时只用稳定标识字段，避免对 summary 等长文本做 filter 导致 PG 删除失败。
     */
    private Map<String, Object> deleteKeysForUpsert(Map<String, Object> metadata) {
        if (metadata == null || metadata.isEmpty()) {
            return Map.of();
        }
        LinkedHashMap<String, Object> keys = new LinkedHashMap<>();
        for (String key : UPSERT_DELETE_KEYS) {
            Object value = metadata.get(key);
            if (value != null) {
                keys.put(key, value);
            }
        }
        if (keys.containsKey("chunkId") && keys.containsKey("vectorType")) {
            LinkedHashMap<String, Object> narrow = new LinkedHashMap<>();
            if (keys.containsKey("projectId")) {
                narrow.put("projectId", keys.get("projectId"));
            }
            narrow.put("vectorType", keys.get("vectorType"));
            narrow.put("chunkId", keys.get("chunkId"));
            return narrow;
        }
        return keys;
    }

    /**
     * 按元数据条件删除向量文档。
     *
     * @param metadata 元数据过滤条件
     */
    public void deleteByMetadata(Map<String, Object> metadata) {
        Filter.Expression expression = buildFilter(metadata);
        if (expression != null) {
            vectorStore().delete(expression);
        }
    }

    /**
     * 相似度检索，支持元数据过滤。
     *
     * @param query          查询文本
     * @param topK           返回条数上限
     * @param metadataFilter 元数据过滤条件，可为 null
     * @return 匹配的文档列表
     */
    public List<Document> similaritySearch(String query, int topK, Map<String, Object> metadataFilter) {
        int fetchSize = metadataFilter == null || metadataFilter.isEmpty() ? topK : topK * 4;
        SearchRequest.Builder builder = SearchRequest.builder().query(query).topK(fetchSize);
        Filter.Expression expression = buildFilter(metadataFilter);
        if (expression != null) {
            builder.filterExpression(expression);
        }
        List<Document> results = vectorStore().similaritySearch(builder.build());
        if (metadataFilter == null || metadataFilter.isEmpty()) {
            return results.stream().limit(topK).collect(Collectors.toList());
        }
        return results.stream()
                .filter(doc -> matchesMetadata(doc.getMetadata(), metadataFilter))
                .limit(topK)
                .collect(Collectors.toList());
    }

    /**
     * 判断文档元数据是否满足全部过滤条件。
     *
     * @param docMeta 文档元数据
     * @param filter  过滤条件
     * @return 全部匹配返回 true
     */
    private boolean matchesMetadata(Map<String, Object> docMeta, Map<String, Object> filter) {
        for (Map.Entry<String, Object> entry : filter.entrySet()) {
            Object docVal = docMeta.get(entry.getKey());
            if (docVal == null || !metadataValueEquals(docVal, entry.getValue())) {
                return false;
            }
        }
        return true;
    }

    /**
     * 比较元数据字段值是否相等，数值类型按 long 比较。
     *
     * @param docVal    文档侧值
     * @param filterVal 过滤侧值
     * @return 相等返回 true
     */
    private boolean metadataValueEquals(Object docVal, Object filterVal) {
        if (docVal instanceof Number docNum && filterVal instanceof Number filterNum) {
            return docNum.longValue() == filterNum.longValue();
        }
        return String.valueOf(docVal).equals(String.valueOf(filterVal));
    }

    /**
     * 将元数据 Map 构建为向量库过滤表达式。
     *
     * @param metadata 元数据条件
     * @return 过滤表达式，无条件时返回 null
     */
    private Filter.Expression buildFilter(Map<String, Object> metadata) {
        if (metadata == null || metadata.isEmpty()) {
            return null;
        }
        Map<String, Object> ordered = metadata instanceof LinkedHashMap<?, ?>
                ? metadata
                : new LinkedHashMap<>(metadata);
        FilterExpressionBuilder builder = new FilterExpressionBuilder();
        List<FilterExpressionBuilder.Op> parts = new ArrayList<>();
        for (Map.Entry<String, Object> entry : ordered.entrySet()) {
            parts.add(builder.eq(entry.getKey(), entry.getValue()));
        }
        FilterExpressionBuilder.Op combined = parts.getFirst();
        for (int i = 1; i < parts.size(); i++) {
            combined = builder.and(combined, parts.get(i));
        }
        return combined.build();
    }
}
