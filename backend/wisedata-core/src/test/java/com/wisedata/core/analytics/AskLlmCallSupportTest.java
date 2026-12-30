package com.wisedata.core.analytics;

import org.junit.jupiter.api.Test;

import java.util.concurrent.Executors;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AskLlmCallSupportTest {

    @Test
    void returnsModelText() throws Exception {
        var pool = Executors.newSingleThreadExecutor();
        try {
            AskLlmCallSupport support = new AskLlmCallSupport(pool);
            assertEquals("ok", support.call(() -> "ok", 2));
        } finally {
            pool.shutdownNow();
        }
    }

    @Test
    void timeoutCancelsWait() throws Exception {
        var pool = Executors.newSingleThreadExecutor();
        AtomicBoolean interrupted = new AtomicBoolean();
        try {
            AskLlmCallSupport support = new AskLlmCallSupport(pool);
            assertThrows(TimeoutException.class, () -> support.call(() -> {
                try {
                    Thread.sleep(3_000);
                } catch (InterruptedException ex) {
                    interrupted.set(true);
                    Thread.currentThread().interrupt();
                }
                return "late";
            }, 1));
            long deadline = System.currentTimeMillis() + 1_000;
            while (!interrupted.get() && System.currentTimeMillis() < deadline) {
                Thread.sleep(20);
            }
            assertTrue(interrupted.get());
        } finally {
            pool.shutdownNow();
        }
    }
}
