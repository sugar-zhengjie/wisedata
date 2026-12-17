package com.wisedata.core.knowledge;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.wisedata.common.auth.ProjectPermission;
import com.wisedata.common.context.ProjectContext;
import com.wisedata.common.context.ProjectContextHolder;
import com.wisedata.common.enums.JobRunStatus;
import com.wisedata.common.enums.PlatformJobType;
import com.wisedata.common.exception.BizException;
import com.wisedata.core.auth.ProjectAuthorizationService;
import com.wisedata.core.entity.PlatformJob;
import com.wisedata.core.mapper.PlatformJobMapper;
import com.wisedata.core.platform.PlatformJobService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.LinkedHashMap;
import java.util.Map;

@Service
@RequiredArgsConstructor
public class BusinessTermReindexService {

    private final ProjectAuthorizationService projectAuthorizationService;
    private final PlatformJobService platformJobService;
    private final PlatformJobMapper platformJobMapper;
    private final BusinessTermReindexWorker worker;

    /**
     * 异步分批重新向量化当前项目全部术语。
     */
    public Map<String, Object> enqueueAsync(String triggerBy) {
        projectAuthorizationService.assertPermission(ProjectPermission.KNOWLEDGE_WRITE);
        long projectId = ProjectContextHolder.requireProjectId();
        assertNoConcurrentJob(projectId);

        ProjectContext ctx = ProjectContextHolder.get();
        PlatformJob job = platformJobService.create(
                PlatformJobType.TERM_REVECTORIZE,
                "project",
                projectId,
                null,
                triggerBy != null ? triggerBy : "ui");
        worker.run(job.getId(), projectId, ctx);

        Map<String, Object> out = new LinkedHashMap<>();
        out.put("jobId", job.getId());
        out.put("status", JobRunStatus.PENDING.name());
        out.put("message", "已向量化任务已提交，请在「平台作业」查看进度");
        return out;
    }

    private void assertNoConcurrentJob(long projectId) {
        Long running = platformJobMapper.selectCount(new LambdaQueryWrapper<PlatformJob>()
                .eq(PlatformJob::getJobType, PlatformJobType.TERM_REVECTORIZE.name())
                .eq(PlatformJob::getRefId, projectId)
                .in(PlatformJob::getStatus, JobRunStatus.PENDING.name(), JobRunStatus.RUNNING.name()));
        if (running != null && running > 0) {
            throw new BizException("当前项目已有术语向量化作业在执行，请稍后在「平台作业」查看");
        }
    }
}