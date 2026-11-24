package com.wisedata.core.knowledge;

import com.wisedata.common.context.ProjectContextHolder;
import com.wisedata.core.config.RagProperties;
import com.wisedata.core.entity.KnowledgeChunk;
import com.wisedata.core.mapper.KnowledgeChunkMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.ai.document.Document;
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

    public List<RankedChunk> retrieve(String query, String vectorType, Map<String, Object> extraFilter) {
        if (!StringUtils.hasText(query)) {
            return List.of();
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
        if (!ragProperties.isEnabled()) {
            return vectorOnly(query, filter, scores, byId);
        }
        List<Document> vectorHits = vectorStoreService.similaritySearch(query, ragProperties.getVectorTopK(), filter);
        rank(vectorHits, scores, byId, "vector", 1.0);
        try {
            List<KnowledgeChunk> bm25 = knowledgeChunkMapper.bm25Search(projectId, query, ragProperties.getBm25TopK());
            for (int i = 0; i < bm25.size(); i++) {
                KnowledgeChunk k = bm25.get(i);
                double rrf = rrfScore(i + 1);
                scores.merge(k.getId(), rrf, Double::sum);
                byId.putIfAbsent(k.getId(), RankedChunk.fromChunk(k, "bm25"));
            }
        } catch (Exception ignored) {
            // FULLTEXT may be unavailable until migration
        }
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
        return rerankService.rerank(query, fused);
    }

    private List<RankedChunk> vectorOnly(String query, Map<String, Object> filter,
                                         Map<Long, Double> scores, Map<Long, RankedChunk> byId) {
        List<Document> vectorHits = vectorStoreService.similaritySearch(query, ragProperties.getVectorTopK(), filter);
        rank(vectorHits, scores, byId, "vector", 1.0);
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