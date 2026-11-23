package com.wisedata.core.knowledge;

import com.wisedata.core.config.RagProperties;
import com.wisedata.core.model.AiModelRegistry;
import lombok.RequiredArgsConstructor;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.stereotype.Service;

import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

@Service
@RequiredArgsConstructor
public class RerankService {

    private static final Pattern SCORE_PATTERN = Pattern.compile("(\\d+(?:\\.\\d+)?)");

    private final RagProperties ragProperties;
    private final AiModelRegistry aiModelRegistry;

    public List<HybridKnowledgeRetriever.RankedChunk> rerank(String query, List<HybridKnowledgeRetriever.RankedChunk> candidates) {
        if (query == null || candidates == null || candidates.isEmpty()) {
            return candidates;
        }
        if (ragProperties.isLlmRerankEnabled()) {
            Optional<ChatModel> rerankModel = aiModelRegistry.getRerankChatModelOptional();
            if (rerankModel.isPresent()) {
                llmRerank(query, candidates, rerankModel.get());
                return candidates.stream()
                        .sorted(Comparator.comparingDouble(HybridKnowledgeRetriever.RankedChunk::getScore).reversed())
                        .limit(ragProperties.getRerankTopK())
                        .toList();
            }
        }
        return overlapRerank(query, candidates);
    }

    private void llmRerank(String query, List<HybridKnowledgeRetriever.RankedChunk> candidates, ChatModel model) {
        int limit = Math.min(candidates.size(), ragProperties.getRerankTopK() * 2);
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