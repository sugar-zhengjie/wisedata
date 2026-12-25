package com.wisedata.core.knowledge;

import com.wisedata.core.model.AiModelRegistry;
import lombok.RequiredArgsConstructor;
import org.springframework.ai.document.Document;
import org.springframework.ai.vectorstore.SearchRequest;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.ai.vectorstore.filter.Filter;
import org.springframework.ai.vectorstore.filter.FilterExpressionBuilder;
import org.springframework.stereotype.Service;
import org.springframework.util.CollectionUtils;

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
    private final EmbeddingApiThrottle embeddingApiThrottle;

    private VectorStore vectorStore() {
        return modelRegistry.getVectorStore();
    }

    public void add(Document document) {
        embeddingApiThrottle.runWithRetry(() -> vectorStore().add(List.of(document)));
    }

    public void addAll(List<Document> documents) {
        if (CollectionUtils.isEmpty(documents)) {
            return;
        }
        embeddingApiThrottle.runBatches(documents, batch -> {
            @SuppressWarnings("unchecked")
            List<Document> docs = (List<Document>) batch;
            vectorStore().add(docs);
        });
    }

    public void upsert(Document document) {
        deleteByMetadata(deleteKeysForUpsert(document.getMetadata()));
        add(document);
    }

    public void insertAllAfterPurge(List<Document> documents) {
        addAll(documents);
    }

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

    public void deleteByMetadata(Map<String, Object> metadata) {
        Filter.Expression expression = buildFilter(metadata);
        if (expression != null) {
            vectorStore().delete(expression);
        }
    }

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

    private boolean matchesMetadata(Map<String, Object> docMeta, Map<String, Object> filter) {
        for (Map.Entry<String, Object> entry : filter.entrySet()) {
            Object docVal = docMeta.get(entry.getKey());
            if (docVal == null || !metadataValueEquals(docVal, entry.getValue())) {
                return false;
            }
        }
        return true;
    }

    private boolean metadataValueEquals(Object docVal, Object filterVal) {
        if (docVal instanceof Number docNum && filterVal instanceof Number filterNum) {
            return docNum.longValue() == filterNum.longValue();
        }
        return String.valueOf(docVal).equals(String.valueOf(filterVal));
    }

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