package com.wisedata.common.observability;

import org.slf4j.Logger;

import java.util.Locale;

/**
 * 分步耗时（秒）日志与 runLog 附注，便于定位 ETL / AI 草案卡住位置。
 */
public final class StepTimings {

    private StepTimings() {
    }

    public static long start() {
        return System.nanoTime();
    }

    public static double secondsSince(long startNanos) {
        return (System.nanoTime() - startNanos) / 1_000_000_000.0;
    }

    public static double millisSince(long startNanos) {
        return (System.nanoTime() - startNanos) / 1_000_000.0;
    }

    public static String formatSec(double seconds) {
        return String.format(Locale.ROOT, "%.3fs", seconds);
    }

    public static String formatSec(long startNanos) {
        return formatSec(secondsSince(startNanos));
    }

    public static void logStep(Logger log, String traceId, String step, long stepStartNanos) {
        log.info("[{}] step={} duration={}", traceId, step, formatSec(stepStartNanos));
    }

    public static void logStep(Logger log, String traceId, String step, long stepStartNanos, String detail) {
        if (detail == null || detail.isBlank()) {
            logStep(log, traceId, step, stepStartNanos);
            return;
        }
        log.info("[{}] step={} duration={} {}", traceId, step, formatSec(stepStartNanos), detail);
    }

    public static String bullet(String step, long stepStartNanos) {
        return step + ": " + formatSec(stepStartNanos);
    }

    public static String nodeTimingBlock(long loadMs, long normalizeMs, long executeMs, long persistMs, long totalMs,
                                         String transformMode) {
        StringBuilder sb = new StringBuilder();
        sb.append("--- 节点耗时 ---\n");
        sb.append(String.format(Locale.ROOT, "load: %.3fs\n", loadMs / 1000.0));
        if ("structured".equals(transformMode)) {
            sb.append(String.format(Locale.ROOT, "transform(structured): %.3fs\n", executeMs / 1000.0));
        } else if ("agent".equals(transformMode)) {
            if (normalizeMs > 0) {
                sb.append(String.format(Locale.ROOT, "normalize: %.3fs\n", normalizeMs / 1000.0));
            }
            if (executeMs > 0) {
                sb.append(String.format(Locale.ROOT, "execute: %.3fs\n", executeMs / 1000.0));
            }
        } else {
            sb.append(String.format(Locale.ROOT, "transform: %.3fs\n", (normalizeMs + executeMs) / 1000.0));
        }
        sb.append(String.format(Locale.ROOT, "persist: %.3fs\n", persistMs / 1000.0));
        sb.append(String.format(Locale.ROOT, "total: %.3fs", totalMs / 1000.0));
        return sb.toString();
    }
}