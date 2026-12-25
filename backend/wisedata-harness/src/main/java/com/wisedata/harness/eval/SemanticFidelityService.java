package com.wisedata.harness.eval;

import com.wisedata.core.model.AiModelRegistry;
import com.wisedata.harness.persistence.HarnessEvalGolden;
import com.wisedata.harness.persistence.HarnessEvalGoldenMapper;
import com.wisedata.harness.persistence.HarnessEvalGoldenRun;
import com.wisedata.harness.persistence.HarnessEvalGoldenRunMapper;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.document.Document;
import org.springframework.ai.embedding.EmbeddingModel;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

@Slf4j
@Service
@RequiredArgsConstructor
public class SemanticFidelityService {

    private final HarnessEvalGoldenMapper goldenMapper;
    private final HarnessEvalGoldenRunMapper goldenRunMapper;
    private final AiModelRegistry modelRegistry;

    public double similarity(String expected, String actual) {
        if (expected == null || actual == null) {
            return 0;
        }
        try {
            EmbeddingModel embeddingModel = modelRegistry.getEmbeddingModel();
            float[] a = embeddingModel.embed(new Document(expected));
            float[] b = embeddingModel.embed(new Document(actual));
            return cosine(a, b);
        } catch (Exception e) {
            log.debug("embedding similarity fallback: {}", e.getMessage());
            return lexicalSimilarity(expected, actual);
        }
    }

    public Map<String, Object> runAllGolden(java.util.function.BiFunction<String, String, String> executor) {
        List<HarnessEvalGolden> cases = goldenMapper.selectList(new LambdaQueryWrapper<HarnessEvalGolden>()
                .eq(HarnessEvalGolden::getProjectId, com.wisedata.common.context.ProjectContextHolder.requireProjectId())
                .eq(HarnessEvalGolden::getEnabled, true));
        List<Map<String, Object>> results = new ArrayList<>();
        int passed = 0;
        double simSum = 0;
        for (HarnessEvalGolden g : cases) {
            String mode = g.getEvalMode() == null ? "REPLY" : g.getEvalMode().toUpperCase(Locale.ROOT);
            if (!"REPLY".equals(mode)) {
                continue;
            }
            String actual = executor.apply(g.getAgentType(), g.getUserPrompt());
            double sim = similarity(g.getExpectedReply(), actual != null ? actual : "");
            boolean ok = sim >= (g.getMinSimilarity() != null ? g.getMinSimilarity() : 0.75);
            if (ok) {
                passed++;
            }
            simSum += sim;
            HarnessEvalGoldenRun run = new HarnessEvalGoldenRun();
            run.setGoldenId(g.getId());
            run.setActualReply(actual);
            run.setSimilarity(sim);
            run.setPassed(ok);
            run.setRanAt(LocalDateTime.now());
            goldenRunMapper.insert(run);
            results.add(Map.of(
                    "caseCode", g.getCaseCode(),
                    "similarity", sim,
                    "passed", ok));
        }
        Map<String, Object> summary = new HashMap<>();
        summary.put("total", cases.size());
        summary.put("passed", passed);
        summary.put("passRate", cases.isEmpty() ? 1.0 : (double) passed / cases.size());
        summary.put("avgSemanticSimilarity", cases.isEmpty() ? 0 : simSum / cases.size());
        summary.put("results", results);
        return summary;
    }

    private double cosine(float[] a, float[] b) {
        if (a.length != b.length || a.length == 0) {
            return lexicalSimilarity("", "");
        }
        double dot = 0, na = 0, nb = 0;
        for (int i = 0; i < a.length; i++) {
            dot += a[i] * b[i];
            na += a[i] * a[i];
            nb += b[i] * b[i];
        }
        if (na == 0 || nb == 0) {
            return 0;
        }
        return dot / (Math.sqrt(na) * Math.sqrt(nb));
    }

    private double lexicalSimilarity(String expected, String actual) {
        String e = expected.toLowerCase(Locale.ROOT);
        String a = actual.toLowerCase(Locale.ROOT);
        if (a.contains(e) || e.contains(a)) {
            return 0.85;
        }
        return a.isEmpty() ? 0 : 0.3;
    }
}