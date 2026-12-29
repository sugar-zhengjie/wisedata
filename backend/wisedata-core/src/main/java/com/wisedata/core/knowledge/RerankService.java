package com.wisedata.core.knowledge;

import com.wisedata.common.workflow.WorkflowTraceRecorder;
import com.wisedata.core.config.RagProperties;
import com.wisedata.core.model.AiModelRegistry;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.stereotype.Service;

import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Locale;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

@Slf4j
@Service
@RequiredArgsConstructor
public class RerankService {

    private static final Pattern SCORE_PATTERN = Pattern.compile("(\\d+(?:\\.\\d+)?)");

    private final RagProperties ragProperties;
    private final AiModelRegistry aiModelRegistry;
    private final ObjectProvider<WorkflowTraceRecorder> workflowTraceRecorder;

    public List<HybridKnowledgeRetriever.RankedChunk> rerank(String query, List<HybridKnowledgeRetriever.RankedChunk> candidates) {
        return rerank(null, null, query, candidates);
    }

    public List<HybridKnowledgeRetriever.RankedChunk> rerank(String sessionId, String parentSpanId, String query,
                                                           List<HybridKnowledgeRetriever.RankedChunk> candidates) {
        if (query == null || candidates == null || candidates.isEmpty()) {
            return candidates;
        }
        WorkflowTraceRecorder trace = workflowTraceRecorder.getIfAvailable();
        String rerankSpan = null;
        String mode = "overlap";
        if (trace != null && sessionId != null && parentSpanId != null) {
            rerankSpan = trace.openSpan(sessionId, "rag_rerank", "重排序 Rerank", parentSpanId, Map.of());
        }
        try {
            if (ragProperties.isLlmRerankEnabled() && !RagRequestContext.skipLlmRerank()) {
                Optional<ChatModel> rerankModel = aiModelRegistry.getRerankChatModelOptional();
                if (rerankModel.isPresent()) {
                    mode = "llm";
                    try {
                        llmRerank(query, candidates, rerankModel.get());
                        List<HybridKnowledgeRetriever.RankedChunk> out = candidates.stream()
                                .sorted(Comparator.comparingDouble(HybridKnowledgeRetriever.RankedChunk::getScore).reversed())
                                .limit(ragProperties.getRerankTopK())
                                .toList();
                        closeRerank(trace, sessionId, rerankSpan, "success", mode, out.size());
                        return out;
                    } catch (RuntimeException llmEx) {
                        log.warn("LLM rerank failed, using overlap fallback: {}", llmEx.getMessage());
                        mode = "overlap-llm-failed";
                    }
                }
            }
            List<HybridKnowledgeRetriever.RankedChunk> out = overlapRerank(query, candidates);
            closeRerank(trace, sessionId, rerankSpan, "success", mode, out.size());
            return out;
        } catch (RuntimeException e) {
            log.warn("Rerank failed, overlap fallback: {}", e.getMessage());
            List<HybridKnowledgeRetriever.RankedChunk> out = overlapRerank(query, candidates);
            closeRerank(trace, sessionId, rerankSpan, "degraded", "overlap-fallback", out.size());
            return out;
        }
    }

    private static void closeRerank(WorkflowTraceRecorder trace, String sessionId, String spanId, String status,
                                    String mode, int outCount) {
        if (trace == null || sessionId == null || spanId == null) {
            return;
        }
        trace.closeSpan(sessionId, spanId, status, outCount + " 条输出",
                Map.of("mode", mode, "outputCount", outCount));
    }

    private void llmRerank(String query, List<HybridKnowledgeRetriever.RankedChunk> candidates, ChatModel model) {
        int cap = Math.max(1, ragProperties.getLlmRerankMaxCandidates());
        int limit = Math.min(candidates.size(), Math.min(ragProperties.getRerankTopK() * 2, cap));
        for (int i = 0; i < limit; i++) {
            HybridKnowledgeRetriever.RankedChunk c = candidates.get(i);
            String summary = c.getSummary() != null ? c.getSummary() : "";
            String prompt = """
                    你是检索重排器。仅输出 0 到 10 之间的一个数字，表示文档与查询的相关度。
                    查询：%s
                    文档摘要：%s
                    """.formatted(query, summary.length() > 500 ? summary.substring(0, 499) : summary);
            try {
                ChatResponse resp = model.call(new Prompt(prompt));
                String text = resp.getResult().getOutput().getText();
                double llmScore = parseScore(text);
                c.setScore(c.getScore() + llmScore * 0.12);
            } catch (Exception ignored) {
                // 单条失败不阻断
            }
        }
    }

    private static double parseScore(String text) {
        if (text == null) {
            return 0;
        }
        Matcher m = SCORE_PATTERN.matcher(text.trim());
        if (m.find()) {
            double v = Double.parseDouble(m.group(1));
            return Math.min(10, Math.max(0, v));
        }
        return 0;
    }

    private List<HybridKnowledgeRetriever.RankedChunk> overlapRerank(String query, List<HybridKnowledgeRetriever.RankedChunk> candidates) {
        String q = query.toLowerCase(Locale.ROOT);
        for (HybridKnowledgeRetriever.RankedChunk c : candidates) {
            String summary = c.getSummary() != null ? c.getSummary().toLowerCase(Locale.ROOT) : "";
            double overlap = 0;
            for (String token : q.split("\\s+")) {
                if (token.length() > 1 && summary.contains(token)) {
                    overlap += 1;
                }
            }
            c.setScore(c.getScore() + overlap * 0.15);
        }
        return candidates.stream()
                .sorted(Comparator.comparingDouble(HybridKnowledgeRetriever.RankedChunk::getScore).reversed())
                .limit(ragProperties.getRerankTopK())
                .toList();
    }
}