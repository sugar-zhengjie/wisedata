package com.wisedata.core.platform;

import com.wisedata.common.enums.JobRunStatus;
import com.wisedata.common.enums.PlatformJobType;
import com.wisedata.core.entity.PlatformJob;
import com.wisedata.core.mapper.PlatformJobMapper;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.List;

@Service
@RequiredArgsConstructor
public class PlatformJobService {

    private final PlatformJobMapper platformJobMapper;

    public PlatformJob create(PlatformJobType type, String refType, Long refId, String sessionId, String triggerBy) {
        PlatformJob job = new PlatformJob();
        job.setJobType(type.name());
        job.setStatus(JobRunStatus.PENDING.name());
        job.setRefType(refType);
        job.setRefId(refId);
        job.setSessionId(sessionId);
        job.setTriggerBy(triggerBy != null ? triggerBy : "system");
        job.setCreatedAt(LocalDateTime.now());
        platformJobMapper.insert(job);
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
                .orderByDesc(PlatformJob::getId)
                .last("LIMIT " + Math.min(limit, 200)));
    }

    public PlatformJob get(Long id) {
        return platformJobMapper.selectById(id);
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