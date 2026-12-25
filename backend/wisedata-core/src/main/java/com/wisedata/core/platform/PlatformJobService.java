package com.wisedata.core.platform;

import com.wisedata.common.context.ProjectContextHolder;
import com.wisedata.common.enums.JobRunStatus;
import com.wisedata.common.enums.PlatformJobType;
import com.wisedata.common.exception.BizException;
import com.wisedata.core.project.ProjectResourceGuard;
import com.wisedata.core.entity.PlatformJob;
import com.wisedata.core.mapper.PlatformJobMapper;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.List;

@Slf4j
@Service
@RequiredArgsConstructor
public class PlatformJobService {

    private final PlatformJobMapper platformJobMapper;

    public PlatformJob create(PlatformJobType type, String refType, Long refId, String sessionId, String triggerBy) {
        return create(type, refType, refId, sessionId, triggerBy, null);
    }

    public PlatformJob create(PlatformJobType type, String refType, Long refId, String sessionId, String triggerBy,
                              Long projectId) {
        PlatformJob job = new PlatformJob();
        job.setJobType(type.name());
        job.setStatus(JobRunStatus.PENDING.name());
        job.setRefType(refType);
        job.setRefId(refId);
        job.setSessionId(sessionId);
        job.setTriggerBy(triggerBy != null ? triggerBy : "system");
        job.setProjectId(projectId != null ? projectId : ProjectContextHolder.requireProjectId());
        job.setCreatedAt(LocalDateTime.now());
        platformJobMapper.insert(job);
        log.info("Platform job created id={} type={} refType={} refId={} projectId={}",
                job.getId(), type, refType, refId, job.getProjectId());
        return job;
    }

    public void markRunning(Long id) {
        PlatformJob job = platformJobMapper.selectById(id);
        if (job == null) {
            return;
        }
        job.setStatus(JobRunStatus.RUNNING.name());
        job.setStartedAt(LocalDateTime.now());
        platformJobMapper.updateById(job);
        log.info("Platform job running id={} type={}", id, job.getJobType());
    }

    public void markFinished(Long id, JobRunStatus status, String errorMsg) {
        PlatformJob job = platformJobMapper.selectById(id);
        if (job == null) {
            return;
        }
        job.setStatus(status.name());
        job.setErrorMsg(errorMsg);
        job.setFinishedAt(LocalDateTime.now());
        platformJobMapper.updateById(job);
        log.info("Platform job finished id={} status={} summary={}", id, status,
                errorMsg != null && errorMsg.length() > 120 ? errorMsg.substring(0, 120) + "…" : errorMsg);
    }

    /** 运行中进度/结果摘要（写入 error_msg，平台作业列表展示） */
    public void updateProgress(Long id, String progressMsg) {
        PlatformJob job = platformJobMapper.selectById(id);
        if (job == null) {
            return;
        }
        job.setErrorMsg(progressMsg);
        platformJobMapper.updateById(job);
    }

    public List<PlatformJob> listRecent(int limit) {
        return platformJobMapper.selectList(new LambdaQueryWrapper<PlatformJob>()
                .eq(PlatformJob::getProjectId, ProjectContextHolder.requireProjectId())
                .orderByDesc(PlatformJob::getId)
                .last("LIMIT " + Math.min(limit, 200)));
    }

    public com.wisedata.common.web.PageResult<PlatformJob> page(com.wisedata.common.web.PageQuery query) {
        return com.wisedata.core.persistence.MapperPage.select(platformJobMapper, new LambdaQueryWrapper<PlatformJob>()
                .eq(PlatformJob::getProjectId, ProjectContextHolder.requireProjectId())
                .orderByDesc(PlatformJob::getId), query);
    }

    public PlatformJob get(Long id) {
        PlatformJob job = platformJobMapper.selectById(id);
        if (job == null) {
            throw new BizException("job not found");
        }
        ProjectResourceGuard.assertSameProject(job.getProjectId(), "平台作业");
        return job;
    }

    public void updateRef(Long id, String refType, Long refId) {
        PlatformJob job = platformJobMapper.selectById(id);
        if (job == null) {
            return;
        }
        job.setRefType(refType);
        job.setRefId(refId);
        platformJobMapper.updateById(job);
    }
}