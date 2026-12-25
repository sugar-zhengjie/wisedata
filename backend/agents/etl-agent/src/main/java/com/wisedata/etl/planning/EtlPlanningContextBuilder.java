package com.wisedata.etl.planning;

import com.wisedata.common.context.ProjectContextHolder;
import com.wisedata.core.dataset.DatasetService;
import com.wisedata.core.entity.DsDataset;
import com.wisedata.core.entity.DsDatasetColumn;
import com.wisedata.core.knowledge.BusinessKnowledgeService;
import com.wisedata.core.knowledge.HybridKnowledgeRetriever;
import com.wisedata.core.knowledge.SchemaVectorService;
import com.wisedata.core.semantic.SemanticService;
import com.wisedata.core.entity.SemMetric;
import com.wisedata.common.observability.StepTimings;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.document.Document;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.util.*;
import java.util.stream.Collectors;

@Slf4j
@Service
@RequiredArgsConstructor
public class EtlPlanningContextBuilder {

    private final DatasetService datasetService;
    private final SchemaVectorService schemaVectorService;
    private final HybridKnowledgeRetriever hybridKnowledgeRetriever;
    private final BusinessKnowledgeService businessKnowledgeService;
    private final SemanticService semanticService;

    public EtlPlanningContext build(String userMessage, List<Long> datasetIdsFilter) {
        return build(userMessage, datasetIdsFilter, null);
    }

    public EtlPlanningContext build(String userMessage, List<Long> datasetIdsFilter, String traceId) {
        String q = userMessage != null ? userMessage.trim() : "";
        long listStart = StepTimings.start();
        List<DsDataset> all = datasetService.listWarehouseSemantic();
        List<DsDataset> selected = all;
        if (datasetIdsFilter != null && !datasetIdsFilter.isEmpty()) {
            Set<Long> allow = new HashSet<>(datasetIdsFilter);
            selected = all.stream().filter(d -> allow.contains(d.getId())).toList();
        }

        boolean focusedInput = datasetIdsFilter != null && !datasetIdsFilter.isEmpty();

        List<Map<String, Object>> datasetSummaries = new ArrayList<>();
        for (DsDataset ds : selected.stream().limit(40).toList()) {
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("id", ds.getId());
            row.put("code", ds.getCode());
            row.put("name", ds.getName());
            row.put("layer", ds.getLayer());
            row.put("storageRef", ds.getStorageRef());
            List<DsDatasetColumn> cols = datasetService.listColumns(ds.getId());
            row.put("columns", cols.stream().limit(50).map(c -> Map.of(
                    "name", c.getColumnName(),
                    "type", c.getColumnType(),
                    "alias", c.getColumnAlias() != null ? c.getColumnAlias() : "",
                    "comment", c.getColumnComment() != null ? c.getColumnComment() : ""
            )).toList());
            datasetSummaries.add(row);
        }
        if (traceId != null) {
            StepTimings.logStep(log, traceId, "ctx_list_datasets", listStart,
                    "count=" + datasetSummaries.size());
        }

        long ragStart = StepTimings.start();
        List<String> rag = focusedInput ? List.of()
                : hybridKnowledgeRetriever.retrieve(q, null, null).stream()
                        .map(c -> c.getSummary() != null ? c.getSummary() : c.getContent())
                        .filter(StringUtils::hasText)
                        .limit(8)
                        .toList();
        if (traceId != null) {
            StepTimings.logStep(log, traceId, "ctx_hybrid_rag", ragStart, "hits=" + rag.size());
        }

        Long primaryId = selected.isEmpty() ? null : selected.getFirst().getId();
        long schemaStart = StepTimings.start();
        List<String> schemaSnippets = focusedInput ? List.of()
                : schemaVectorService.search(q, 6, primaryId).stream()
                        .map(Document::getText)
                        .filter(StringUtils::hasText)
                        .limit(6)
                        .toList();
        if (traceId != null) {
            StepTimings.logStep(log, traceId, "ctx_schema_vector", schemaStart, "hits=" + schemaSnippets.size());
        }

        List<Long> dsIds = selected.stream().map(DsDataset::getId).toList();
        long termsStart = StepTimings.start();
        List<String> terms = businessKnowledgeService.searchForContext(q, 8, dsIds).stream()
                .map(Document::getText)
                .filter(StringUtils::hasText)
                .limit(8)
                .toList();
        if (traceId != null) {
            StepTimings.logStep(log, traceId, "ctx_business_terms", termsStart, "hits=" + terms.size());
        }

        long semStart = StepTimings.start();
        List<String> semantic = semanticService.listPublishedMetrics().stream()
                .limit(30)
                .map(SemMetric::getCode)
                .filter(code -> !q.isEmpty() && q.toLowerCase(Locale.ROOT).contains(code.toLowerCase(Locale.ROOT)))
                .limit(8)
                .collect(Collectors.toList());
        if (traceId != null) {
            StepTimings.logStep(log, traceId, "ctx_semantic_hints", semStart, "hits=" + semantic.size());
        }

        return EtlPlanningContext.builder()
                .datasets(datasetSummaries)
                .schemaSnippets(schemaSnippets)
                .ragEvidence(rag)
                .businessTerms(terms)
                .semanticHints(semantic)
                .build();
    }
}