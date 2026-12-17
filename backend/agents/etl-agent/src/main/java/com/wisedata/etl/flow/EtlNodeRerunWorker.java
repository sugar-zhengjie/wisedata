package com.wisedata.etl.flow;

import com.wisedata.common.context.ProjectContext;
import com.wisedata.common.context.ProjectContextHolder;
import com.wisedata.common.enums.JobRunStatus;
import com.wisedata.common.enums.RunMode;
import com.wisedata.core.entity.EtlJobRun;
import com.wisedata.core.mapper.EtlJobRunMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;

@Slf4j
@Service
@RequiredArgsConstructor
public class EtlNodeRerunWorker {

    private final DagExecutionEngine dagExecutionEngine;
    private final EtlJobRunMapper jobRunMapper;

    @Async("etlRerunExecutor")
    public void rerun(Long jobId, Long flowId, String targetNodeKey, ProjectContext projectContext) {
        if (projectContext != null) {
            ProjectContextHolder.set(projectContext);
        }
        try {
            dagExecutionEngine.runExistingJob(jobId, flowId, RunMode.NODE_RERUN, targetNodeKey, null);
        } catch (Exception e) {
            log.error("async node rerun failed, jobId={}, flowId={}, nodeKey={}", jobId, flowId, targetNodeKey, e);
            markJobFailed(jobId, e.getMessage());
        } finally {
            ProjectContextHolder.clear();
        }
    }

    private void markJobFailed(Long jobId, String message) {
        EtlJobRun job = jobRunMapper.selectById(jobId);
        if (job == null || JobRunStatus.SUCCESS.name().equals(job.getStatus())
                || JobRunStatus.FAILED.name().equals(job.getStatus())) {
            return;
        }
        job.setStatus(JobRunStatus.FAILED.name());
        job.setErrorMsg(message != null ? message : "async rerun failed");
        job.setFinishedAt(LocalDateTime.now());
        jobRunMapper.updateById(job);
    }
}