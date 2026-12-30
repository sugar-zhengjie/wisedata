package com.wisedata.harness.orchestration;

import com.wisedata.common.context.ProjectContextHolder;
import com.wisedata.common.exception.BizException;
import com.wisedata.core.config.HarnessProperties;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.locks.ReentrantLock;
import java.util.function.Supplier;

/**
 * Agent 运行准入：同一会话串行，全局和项目限制同时运行数。
 * 对标会话级 thread 隔离和租户 bulkhead，避免并发写坏会话槽位并打满模型。
 */
@Component
public class AgentRunGate {

    private final HarnessProperties harnessProperties;
    private final Semaphore globalRuns;
    private final ConcurrentHashMap<Long, Semaphore> projectRuns = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<String, SessionSlot> sessions = new ConcurrentHashMap<>();

    public AgentRunGate(HarnessProperties harnessProperties) {
        this.harnessProperties = harnessProperties;
        this.globalRuns = new Semaphore(Math.max(1, harnessProperties.getConcurrency().getMaxConcurrentRuns()), true);
    }

    public <T> T call(String sessionId, Supplier<T> action) {
        HarnessProperties.Concurrency conf = harnessProperties.getConcurrency();
        long projectId = ProjectContextHolder.requireProjectId();
        boolean globalHeld = false;
        boolean projectHeld = false;
        SessionSlot slot = null;
        try {
            if (StringUtils.hasText(sessionId)) {
                slot = lockSession(sessionId, conf.getSessionLockWaitMs());
            }
            globalHeld = acquire(globalRuns, conf.getAdmissionWaitMs(), "系统正在处理的对话较多，请稍后重试");
            Semaphore project = projectRuns.computeIfAbsent(projectId,
                    id -> new Semaphore(Math.max(1, conf.getMaxConcurrentRunsPerProject()), true));
            projectHeld = acquire(project, conf.getAdmissionWaitMs(), "当前项目正在处理的对话较多，请稍后重试");
            return action.get();
        } finally {
            if (slot != null) {
                unlockSession(sessionId, slot);
            }
            if (projectHeld) {
                Semaphore project = projectRuns.get(projectId);
                if (project != null) {
                    project.release();
                }
            }
            if (globalHeld) {
                globalRuns.release();
            }
        }
    }

    private SessionSlot lockSession(String sessionId, long waitMs) {
        SessionSlot slot = sessions.compute(sessionId, (key, existing) -> {
            SessionSlot next = existing == null ? new SessionSlot() : existing;
            next.refs++;
            return next;
        });
        try {
            boolean locked = slot.lock.tryLock(Math.max(0, waitMs), TimeUnit.MILLISECONDS);
            if (!locked) {
                releaseRef(sessionId, slot);
                throw new BizException("当前会话正在处理上一条请求，请稍后再试");
            }
            return slot;
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            releaseRef(sessionId, slot);
            throw new BizException("当前会话等待被中断，请稍后重试");
        }
    }

    private void unlockSession(String sessionId, SessionSlot slot) {
        if (slot.lock.isHeldByCurrentThread()) {
            slot.lock.unlock();
        }
        releaseRef(sessionId, slot);
    }

    private void releaseRef(String sessionId, SessionSlot slot) {
        sessions.computeIfPresent(sessionId, (key, current) -> {
            if (current != slot) {
                return current;
            }
            current.refs--;
            return current.refs <= 0 && !current.lock.isLocked() ? null : current;
        });
    }

    private static boolean acquire(Semaphore semaphore, long waitMs, String message) {
        try {
            if (!semaphore.tryAcquire(Math.max(0, waitMs), TimeUnit.MILLISECONDS)) {
                throw new BizException(message);
            }
            return true;
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw new BizException("等待运行配额时被中断，请稍后重试");
        }
    }

    private static final class SessionSlot {
        private final ReentrantLock lock = new ReentrantLock();
        private int refs;
    }
}
