package com.wisedata.core.knowledge;

import com.wisedata.common.context.ProjectContextHolder;
import com.wisedata.core.config.RagProperties;
import com.wisedata.core.entity.KnowledgeChunk;
import com.wisedata.core.mapper.KnowledgeChunkMapper;
import com.wisedata.common.workflow.WorkflowTraceContext;
import com.wisedata.common.workflow.WorkflowTraceRecorder;
import lombok.RequiredArgsConstructor;
import org.springframework.ai.document.Document;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.util.*;

@Service
@RequiredArgsConstructor
public class HybridKnowledgeRetriever {

    private final AgentVectorStoreService vectorStoreService;
    private final KnowledgeChunkMapper knowledgeChunkMapper;
    private final RagProperties ragProperties;
    private final RerankService rerankService;
    private final ObjectProvider<WorkflowTraceRecorder> workflowTraceRecorder;

    public List<RankedChunk> retrieve(String query, String vectorType, Map<String, Object> extraFilter) {
        if (!StringUtils.hasText(query)) {
            return List.of();
        }
        WorkflowTraceRecorder trace = workflowTraceRecorder.getIfAvailable();
        String sessionId = WorkflowTraceContext.session().orElse(null);
        String ragRoot = null;
        if (trace != null && sessionId != null) {
            Map<String, Object> meta = new LinkedHashMap<>();
            meta.put("vectorType", vectorType);
            Object src = WorkflowTraceContext.getAttribute("traceSource");
            if (src != null) {
                meta.put("source", src);
            }
            ragRoot = trace.openSpan(sessionId, "rag_hybrid", "混合知识检索", WorkflowTraceContext.currentParentId(), meta);
        }
        long projectId = ProjectContextHolder.requireProjectId();
        Map<String, Object> filter = new HashMap<>();
        if (extraFilter != null) {
            filter.putAll(extraFilter);
        }
        filter.put("projectId", projectId);
        if (StringUtils.hasText(vectorType)) {
            filter.put("vectorType", vectorType);
        }
        Map<Long, Double> scores = new LinkedHashMap<>();
        Map<Long, RankedChunk> byId = new LinkedHashMap<>();
        try {
            if (!ragProperties.isEnabled()) {
                List<RankedChunk> only = vectorOnly(sessionId, trace, ragRoot, query, filter, scores, byId);
                finishRagRoot(trace, sessionId, ragRoot, only);
                return only;
            }
            String vectorSpan = openChild(trace, sessionId, ragRoot, "rag_vector", "向量召回");
            List<Document> vectorHits = vectorStoreService.similaritySearch(query, ragProperties.getVectorTopK(), filter);
            rank(vectorHits, scores, byId, "vector", 1.0);
            closeChild(trace, sessionId, vectorSpan, "success", vectorHits.size() + " 条命中",
                    Map.of("hitCount", vectorHits.size(), "topK", ragProperties.getVectorTopK()));
            String bm25Span = openChild(trace, sessionId, ragRoot, "rag_bm25", "BM25 召回");
            int bm25Count = 0;
            try {
                List<KnowledgeChunk> bm25 = knowledgeChunkMapper.bm25Search(projectId, query, ragProperties.getBm25TopK());
                bm25Count = bm25.size();
                for (int i = 0; i < bm25.size(); i++) {
                    KnowledgeChunk k = bm25.get(i);
                    double rrf = rrfScore(i + 1);
                    scores.merge(k.getId(), rrf, Double::sum);
                    byId.putIfAbsent(k.getId(), RankedChunk.fromChunk(k, "bm25"));
                }
            } catch (Exception ignored) {
                // FULLTEXT may be unavailable until migration
            }
            closeChild(trace, sessionId, bm25Span, "success", bm25Count + " 条命中",
                    Map.of("hitCount", bm25Count, "topK", ragProperties.getBm25TopK()));
            List<RankedChunk> fused = scores.entrySet().stream()
                    .sorted((a, b) -> Double.compare(b.getValue(), a.getValue()))
                    .limit(ragProperties.getFuseTopK())
                    .map(e -> {
                        RankedChunk c = byId.get(e.getKey());
                        if (c == null) {
                            return null;
                        }
                        c.setScore(e.getValue());
                        return c;
                    })
                    .filter(Objects::nonNull)
                    .toList();
            if (trace != null && sessionId != null && ragRoot != null) {
                trace.record(sessionId, "rag_fuse", "RRF 融合", "success", fused.size() + " 条候选", ragRoot,
                        Map.of("candidateCount", fused.size(), "fuseTopK", ragProperties.getFuseTopK()));
            }
            List<RankedChunk> ranked = rerankService.rerank(sessionId, ragRoot, query, fused);
            finishRagRoot(trace, sessionId, ragRoot, ranked);
            return ranked;
        } catch (RuntimeException e) {
            finishRagRoot(trace, sessionId, ragRoot, List.of(), "failed", e.getMessage());
            throw e;
        }
    }

    private List<RankedChunk> vectorOnly(String sessionId, WorkflowTraceRecorder trace, String ragRoot, String query,
                                         Map<String, Object> filter, Map<Long, Double> scores,
                                         Map<Long, RankedChunk> byId) {
        String vectorSpan = openChild(trace, sessionId, ragRoot, "rag_vector", "向量召回（仅向量）");
        List<Document> vectorHits = vectorStoreService.similaritySearch(query, ragProperties.getVectorTopK(), filter);
        rank(vectorHits, scores, byId, "vector", 1.0);
        closeChild(trace, sessionId, vectorSpan, "success", vectorHits.size() + " 条命中",
                Map.of("hitCount", vectorHits.size()));
        return scores.entrySet().stream()
                .sorted((a, b) -> Double.compare(b.getValue(), a.getValue()))
                .limit(ragProperties.getFuseTopK())
                .map(e -> {
                    RankedChunk c = byId.get(e.getKey());
                    c.setScore(e.getValue());
                    return c;
                })
                .toList();
    }

    private void rank(List<Document> docs, Map<Long, Double> scores, Map<Long, RankedChunk> byId,
                      String channel, double weight) {
        for (int i = 0; i < docs.size(); i++) {
            Document d = docs.get(i);
            Long chunkId = parseChunkId(d.getMetadata());
            if (chunkId == null) {
                continue;
            }
            double rrf = rrfScore(i + 1) * weight;
            scores.merge(chunkId, rrf, Double::sum);
            byId.putIfAbsent(chunkId, RankedChunk.fromDocument(d, channel));
        }
    }

    private double rrfScore(int rank) {
        return 1.0 / (ragProperties.getRrfK() + rank);
    }

    private static String openChild(WorkflowTraceRecorder trace, String sessionId, String parent, String kind,
                                    String label) {
        if (trace == null || sessionId == null || parent == null) {
            return null;
        }
        return trace.openSpan(sessionId, kind, label, parent, Map.of());
    }

    private static void closeChild(WorkflowTraceRecorder trace, String sessionId, String spanId, String status,
                                   String summary, Map<String, Object> meta) {
        if (trace == null || sessionId == null || spanId == null) {
            return;
        }
        trace.closeSpan(sessionId, spanId, status, summary, meta);
    }

    private static void finishRagRoot(WorkflowTraceRecorder trace, String sessionId, String ragRoot,
                                      List<RankedChunk> ranked) {
        finishRagRoot(trace, sessionId, ragRoot, ranked, "success", ranked.size() + " 条入上下文");
    }

    private static void finishRagRoot(WorkflowTraceRecorder trace, String sessionId, String ragRoot,
                                      List<RankedChunk> ranked, String status, String summary) {
        if (trace == null || sessionId == null || ragRoot == null) {
            return;
        }
        List<String> tops = ranked.stream().limit(5).map(HybridKnowledgeRetriever.RankedChunk::getSummary).toList();
        trace.closeSpan(sessionId, ragRoot, status, summary, Map.of("topSummaries", tops));
    }

    private Long parseChunkId(Map<String, Object> metadata) {
        if (metadata == null) {
            return null;
        }
        Object v = metadata.get("chunkId");
        if (v instanceof Number n) {
            return n.longValue();
        }
        if (v instanceof String s && !s.isBlank()) {
            try {
                return Long.parseLong(s);
            } catch (NumberFormatException ignored) {
            }
        }
        return null;
    }

    @lombok.Data
  public static class RankedChunk {
        private Long chunkId;
        private String summary;
        private String content;
        private String channel;
        private double score;
        private Map<String, Object> metadata;

        static RankedChunk fromChunk(KnowledgeChunk k, String channel) {
            RankedChunk r = new RankedChunk();
            r.setChunkId(k.getId());
            r.setSummary(k.getSummary());
            r.setContent(k.getContent());
            r.setChannel(channel);
            return r;
        }

        static RankedChunk fromDocument(Document d, String channel) {
            RankedChunk r = new RankedChunk();
            r.setMetadata(d.getMetadata());
            Object summary = d.getMetadata() != null ? d.getMetadata().get("summary") : null;
            r.setSummary(summary != null ? summary.toString() : summarizeFallback(d.getText()));
            r.setContent(d.getText());
            r.setChannel(channel);
            Object chunkId = d.getMetadata() != null ? d.getMetadata().get("chunkId") : null;
            if (chunkId instanceof Number n) {
                r.setChunkId(n.longValue());
            }
            return r;
        }

        private static String summarizeFallback(String text) {
            if (text == null) {
                return "";
            }
            return text.length() > 280 ? text.substring(0, 279) + "…" : text;
        }
    }
}