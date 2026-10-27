package com.dataagent.etl.flow;

import org.springframework.stereotype.Component;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;

@Component
public class JobCancellationRegistry {

    private final Map<Long, AtomicBoolean> cancelledJobs = new ConcurrentHashMap<>();

    /**
     * 注册作业运行实例，用于后续取消检测。
     *
     * @param jobRunId 作业运行 ID
     */
    public void register(Long jobRunId) {
        cancelledJobs.put(jobRunId, new AtomicBoolean(false));
    }

    /**
     * 标记指定作业为已取消。
     *
     * @param jobRunId 作业运行 ID
     */
    public void cancel(Long jobRunId) {
        cancelledJobs.computeIfAbsent(jobRunId, id -> new AtomicBoolean(false)).set(true);
    }

    /**
     * 判断指定作业是否已被取消。
     *
     * @param jobRunId 作业运行 ID
     * @return 若已取消则返回 true
     */
    public boolean isCancelled(Long jobRunId) {
        AtomicBoolean flag = cancelledJobs.get(jobRunId);
        return flag != null && flag.get();
    }

    /**
     * 清除指定作业的取消注册信息。
     *
     * @param jobRunId 作业运行 ID
     */
    public void clear(Long jobRunId) {
        cancelledJobs.remove(jobRunId);
    }
}
