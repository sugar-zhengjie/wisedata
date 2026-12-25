package com.wisedata.core.knowledge;

import com.wisedata.core.config.EmbeddingApiProperties;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

@Slf4j
@Component
@RequiredArgsConstructor
public class EmbeddingApiThrottle {

    private final EmbeddingApiProperties properties;

    public void runBatches(List<?> items, Consumer<List<?>> batchAction) {
        if (items == null || items.isEmpty()) {
            return;
        }
        int configured = Math.max(1, properties.getBatchSize());
        int cap = Math.max(1, properties.getMaxBatchSize());
        int batchSize = Math.min(configured, cap);
        long delayMs = Math.max(0, properties.getBatchDelayMs());
        for (int i = 0; i < items.size(); i += batchSize) {
            List<?> batch = items.subList(i, Math.min(i + batchSize, items.size()));
            runWithRetry(() -> batchAction.accept(batch));
            if (i + batchSize < items.size() && delayMs > 0) {
                sleepQuiet(delayMs);
            }
        }
    }

    public void runWithRetry(Runnable action) {
        int attempts = 0;
        int max = Math.max(1, properties.getMaxRetriesPerBatch());
        while (attempts < max) {
            attempts++;
            try {
                action.run();
                return;
            } catch (Exception e) {
                if (isRateLimited(e) && attempts < max) {
                    log.warn("嵌入 API 限流，{}ms 后重试 ({}/{})", properties.getRateLimitBackoffMs(), attempts, max);
                    sleepQuiet(properties.getRateLimitBackoffMs());
                    continue;
                }
                throw e;
            }
        }
    }

    public static boolean isRateLimited(Throwable e) {
        Throwable cur = e;
        while (cur != null) {
            String msg = cur.getMessage();
            String simple = cur.getClass().getSimpleName();
            if (msg != null && (msg.contains("429") || msg.contains("request limit"))) {
                return true;
            }
            if (simple.contains("NonTransientAiException") && msg != null && msg.contains("429")) {
                return true;
            }
            cur = cur.getCause();
        }
        return false;
    }

    static void sleepQuiet(long ms) {
        if (ms <= 0) {
            return;
        }
        try {
            Thread.sleep(ms);
        } catch (InterruptedException ie) {
            Thread.currentThread().interrupt();
        }
    }

    static <T> List<List<T>> partition(List<T> items, int batchSize) {
        List<List<T>> out = new ArrayList<>();
        for (int i = 0; i < items.size(); i += batchSize) {
            out.add(items.subList(i, Math.min(i + batchSize, items.size())));
        }
        return out;
    }
}