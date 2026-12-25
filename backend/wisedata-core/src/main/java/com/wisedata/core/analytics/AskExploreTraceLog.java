package com.wisedata.core.analytics;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.util.StringUtils;

import java.util.stream.Collectors;

/**
 * 问数 / 探索规划定位日志。日志名 {@code ask.explore.trace}，便于 {@code logging.level.ask.explore.trace=INFO} 过滤。
 */
public final class AskExploreTraceLog {

    private static final Logger LOG = LoggerFactory.getLogger("ask.explore.trace");
    private static final int TEXT_MAX = 900;
    private static final int SQL_MAX = 1200;

    private AskExploreTraceLog() {
    }

    public static void planPhase(String phase, String detail) {
        if (!LOG.isInfoEnabled()) {
            return;
        }
        LOG.info("[plan] {} {}", phase, detail == null ? "" : detail);
    }

    public static void parsedAsk(NaturalLanguageAskParser.ParsedAsk parsed) {
        if (!LOG.isInfoEnabled() || parsed == null) {
            return;
        }
        String dims = String.join(",", parsed.dimensions());
        String measures = parsed.measures().stream()
                .map(m -> m.key() + ":" + m.kind())
                .collect(Collectors.joining(","));
        String filters = parsed.filters().stream()
                .map(f -> f.columnHint() + f.op() + (f.valueHint() == null ? "" : f.valueHint()))
                .collect(Collectors.joining(";"));
        LOG.info("[parser] dims=[{}] measures=[{}] filters=[{}]", dims, measures, filters);
    }

    public static void plannerHit(String planner, Long datasetId, String metricCode, String sqlOrDetail) {
        LOG.info("[planner] HIT {} datasetId={} metric={} sql={}",
                planner, datasetId, metricCode, trim(sqlOrDetail, SQL_MAX));
    }

    public static void plannerMiss(String planner, String reason) {
        if (StringUtils.hasText(reason)) {
            LOG.info("[planner] miss {} reason={}", planner, reason);
        } else {
            LOG.info("[planner] miss {}", planner);
        }
    }

    public static void plannerSkip(String planner, String reason) {
        LOG.info("[planner] skip {} reason={}", planner, reason);
    }

    public static void llmRequest(int catalogChars, int questionLen) {
        LOG.info("[llm-explore] request catalogChars={} questionLen={}", catalogChars, questionLen);
    }

    public static void llmRawResponse(String raw) {
        LOG.info("[llm-explore] rawResponse {}", trim(raw, TEXT_MAX));
    }

    public static void llmParsed(Long datasetId, String metricAlias, String metricLabel, String sql) {
        LOG.info("[llm-explore] parsed datasetId={} alias={} label={} sql={}",
                datasetId, metricAlias, metricLabel, trim(sql, SQL_MAX));
    }

    public static void llmFailed(String stage, String error) {
        LOG.warn("[llm-explore] {} failed: {}", stage, error);
    }

    public static void slotFiller(String outcome, String message, int candidateCount) {
        LOG.info("[slot-filler] {} msg={} candidates={}", outcome, trim(message, TEXT_MAX), candidateCount);
    }

    public static void harnessWorkflow(String sessionId, String step, String decision, String detail) {
        LOG.info("[harness-workflow] session={} step={} decision={} {}", sessionId, step, decision,
                detail == null ? "" : detail);
    }

    public static void metricGate(String sessionId, boolean resolved, String reason) {
        LOG.info("[harness-workflow] session={} metricResolved={} {}", sessionId, resolved, reason);
    }

    public static void pipeline(String phase, String detail) {
        LOG.info("[ask-pipeline] {} {}", phase, detail == null ? "" : detail);
    }

    private static String trim(String s, int max) {
        if (s == null) {
            return "";
        }
        String oneLine = s.replace('\n', ' ').replace('\r', ' ').trim();
        if (oneLine.length() <= max) {
            return oneLine;
        }
        return oneLine.substring(0, max) + "…";
    }
}