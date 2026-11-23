package com.wisedata.harness.eval;

import com.wisedata.harness.persistence.HarnessAgentRun;
import com.wisedata.harness.persistence.HarnessAgentRunMapper;
import com.wisedata.harness.persistence.HarnessEvalGoldenRun;
import com.wisedata.harness.persistence.HarnessEvalGoldenRunMapper;
import com.wisedata.harness.persistence.HarnessTokenUsage;
import com.wisedata.harness.persistence.HarnessTokenUsageMapper;
import com.wisedata.harness.trace.HarnessTraceMapper;
import com.wisedata.harness.trace.HarnessTraceSpan;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

@Service
@RequiredArgsConstructor
public class EvalMetricsService {

    private final HarnessAgentRunMapper runMapper;
    private final HarnessTraceMapper traceMapper;
    private final HarnessTokenUsageMapper tokenUsageMapper;
    private final HarnessEvalGoldenRunMapper goldenRunMapper;

    public Map<String, Object> summary(int limit) {
        List<HarnessAgentRun> runs = runMapper.selectList(new LambdaQueryWrapper<HarnessAgentRun>()
                .orderByDesc(HarnessAgentRun::getId)
                .last("LIMIT " + Math.min(limit, 500)));
        long total = runs.size();
        long success = runs.stream().filter(r -> Boolean.TRUE.equals(r.getSuccess())).count();
        int promptTokens = runs.stream().mapToInt(r -> r.getPromptTokens() != null ? r.getPromptTokens() : 0).sum();
        int completionTokens = runs.stream().mapToInt(r -> r.getCompletionTokens() != null ? r.getCompletionTokens() : 0).sum();
        List<HarnessTraceSpan> spans = traceMapper.selectList(new LambdaQueryWrapper<HarnessTraceSpan>()
                .orderByDesc(HarnessTraceSpan::getId)
                .last("LIMIT " + Math.min(limit, 200)));
        Map<String, Object> m = new HashMap<>();
        m.put("runCount", total);
        m.put("successRate", total == 0 ? 1.0 : (double) success / total);
        m.put("promptTokens", promptTokens);
        m.put("completionTokens", completionTokens);
        m.put("toolCallCount", spans.size());
        m.put("avgToolDurationMs", spans.isEmpty() ? 0 :
                spans.stream().mapToLong(s -> s.getDurationMs() != null ? s.getDurationMs() : 0).average().orElse(0));
        m.put("recentRuns", runs.stream().limit(20).toList());
        List<HarnessTokenUsage> tokens = tokenUsageMapper.selectList(new LambdaQueryWrapper<HarnessTokenUsage>()
                .orderByDesc(HarnessTokenUsage::getId)
                .last("LIMIT " + Math.min(limit, 200)));
        int apiTokens = tokens.stream().filter(t -> "API".equals(t.getSource()))
                .mapToInt(t -> t.getTotalTokens() != null ? t.getTotalTokens() : 0).sum();
        int estTokens = tokens.stream().filter(t -> !"API".equals(t.getSource()))
                .mapToInt(t -> t.getTotalTokens() != null ? t.getTotalTokens() : 0).sum();
        m.put("tokenUsageApiTotal", apiTokens);
        m.put("tokenUsageEstimateTotal", estTokens);
        List<HarnessEvalGoldenRun> golden = goldenRunMapper.selectList(new LambdaQueryWrapper<HarnessEvalGoldenRun>()
                .orderByDesc(HarnessEvalGoldenRun::getId)
                .last("LIMIT 50"));
        m.put("avgSemanticSimilarity", golden.isEmpty() ? null :
                golden.stream().mapToDouble(g -> g.getSimilarity() != null ? g.getSimilarity() : 0).average().orElse(0));
        m.put("goldenPassRate", golden.isEmpty() ? null :
                golden.stream().filter(g -> Boolean.TRUE.equals(g.getPassed())).count() / (double) golden.size());
        return m;
    }
}