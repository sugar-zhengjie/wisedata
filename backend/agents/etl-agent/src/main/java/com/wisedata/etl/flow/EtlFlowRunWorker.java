package com.wisedata.etl.flow;

import com.wisedata.common.context.ProjectContext;
import com.wisedata.common.context.ProjectContextHolder;
import com.wisedata.common.enums.JobRunStatus;
import com.wisedata.common.enums.RunMode;
import com.wisedata.core.entity.EtlJobRun;
import com.wisedata.core.mapper.EtlJobRunMapper;
import com.wisedata.core.platform.PlatformJobService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;

@Slf4j
@Service
@RequiredArgsConstructor
public class EtlFlowRunWorker {

    private final DagExecutionEngine dagExecutionEngine;
    private final EtlJobRunMapper jobRunMapper;
    private final PlatformJobService platformJobService;

    @Async("etlRerunExecutor")
    public void runAsync(Long jobId, Long flowId, RunMode mode, Long platformJobId, ProjectContext projectContext) {
        if (projectContext != null) {
            ProjectContextHolder.set(projectContext);
        }
        EtlJobRun run = null;
        try {
            run = dagExecutionEngine.runExistingJob(jobId, flowId, mode, null, null);
            if (platformJobId != null && run != null) {
                finishPlatformJob(platformJobId, run);
            }
        } catch (Exception e) {
            log.error("async flow run failed, jobId={}, flowId={}, mode={}", jobId, flowId, mode, e);
            markJobFailed(jobId, e.getMessage());
            if (platformJobId != null) {
                platformJobService.markFinished(platformJobId, JobRunStatus.FAILED,
                        e.getMessage() != null ? e.getMessage() : "async flow run failed");
            }
        } finally {
            ProjectContextHolder.clear();
        }
    }

    private void finishPlatformJob(Long platformJobId, EtlJobRun run) {
        JobRunStatus st;
        try {
            st = JobRunStatus.valueOf(run.getStatus());
        } catch (IllegalArgumentException ex) {
            st = JobRunStatus.FAILED;
        }
        platformJobService.markFinished(platformJobId, st, run.getErrorMsg());
    }

    private void markJobFailed(Long jobId, String message) {
        EtlJobRun job = jobRunMapper.selectById(jobId);
        if (job == null || JobRunStatus.SUCCESS.name().equals(job.getStatus())
                || JobRunStatus.FAILED.name().equals(job.getStatus())) {
            return;
        }
        job.setStatus(JobRunStatus.FAILED.name());
        job.setErrorMsg(message != null ? message : "async flow run failed");
        job.setFinishedAt(LocalDateTime.now());
        jobRunMapper.updateById(job);
    }
}