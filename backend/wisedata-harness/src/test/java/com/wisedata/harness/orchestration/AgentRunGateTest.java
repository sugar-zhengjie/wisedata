package com.wisedata.harness.orchestration;

import com.wisedata.common.context.ProjectContext;
import com.wisedata.common.context.ProjectContextHolder;
import com.wisedata.common.exception.BizException;
import com.wisedata.core.config.HarnessProperties;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AgentRunGateTest {

    @AfterEach
    void clear() {
        ProjectContextHolder.clear();
    }

    @Test
    void sameSessionRunsAreSerialized() throws Exception {
        AgentRunGate gate = gate(4, 4, 2_000);
        ProjectContextHolder.set(new ProjectContext(2L, "test"));
        AtomicInteger inFlight = new AtomicInteger();
        AtomicInteger max = new AtomicInteger();
        CountDownLatch started = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);

        Thread first = new Thread(() -> withProject(() -> gate.call("s1", () -> {
            started.countDown();
            max.accumulateAndGet(inFlight.incrementAndGet(), Math::max);
            await(release);
            inFlight.decrementAndGet();
            return "a";
        })));
        first.start();
        assertTrue(started.await(2, TimeUnit.SECONDS));

        Thread second = new Thread(() -> withProject(() -> gate.call("s1", () -> {
            max.accumulateAndGet(inFlight.incrementAndGet(), Math::max);
            inFlight.decrementAndGet();
            return "b";
        })));
        second.start();
        Thread.sleep(150);
        assertEquals(1, max.get());
        release.countDown();
        first.join(2_000);
        second.join(2_000);
        assertEquals(1, max.get());
    }

    @Test
    void busySessionFailsAfterWait() throws Exception {
        AgentRunGate gate = gate(4, 4, 50);
        CountDownLatch started = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        Thread first = new Thread(() -> withProject(() -> gate.call("s1", () -> {
            started.countDown();
            await(release);
            return "a";
        })));
        first.start();
        assertTrue(started.await(2, TimeUnit.SECONDS));
        withProject(() -> assertThrows(BizException.class, () -> gate.call("s1", () -> "b")));
        release.countDown();
        first.join(2_000);
    }

    private static AgentRunGate gate(int global, int perProject, long sessionWaitMs) {
        HarnessProperties props = new HarnessProperties();
        props.getConcurrency().setMaxConcurrentRuns(global);
        props.getConcurrency().setMaxConcurrentRunsPerProject(perProject);
        props.getConcurrency().setSessionLockWaitMs(sessionWaitMs);
        props.getConcurrency().setAdmissionWaitMs(50);
        return new AgentRunGate(props);
    }

    private static void withProject(Runnable action) {
        ProjectContext previous = ProjectContextHolder.get();
        ProjectContextHolder.set(new ProjectContext(2L, "test"));
        try {
            action.run();
        } finally {
            if (previous != null) {
                ProjectContextHolder.set(previous);
            } else {
                ProjectContextHolder.clear();
            }
        }
    }

    private static void await(CountDownLatch latch) {
        try {
            latch.await(3, TimeUnit.SECONDS);
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
        }
    }
}
