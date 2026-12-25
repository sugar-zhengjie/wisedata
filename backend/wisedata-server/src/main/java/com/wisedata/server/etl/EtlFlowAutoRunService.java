package com.wisedata.server.etl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.wisedata.common.context.ProjectContext;
import com.wisedata.common.context.ProjectContextHolder;
import com.wisedata.common.enums.JobRunStatus;
import com.wisedata.common.enums.RunMode;
import com.wisedata.common.event.EtlFlowAutoApproveRequestedEvent;
import com.wisedata.core.entity.EtlFlow;
import com.wisedata.core.entity.EtlJobRun;
import com.wisedata.core.entity.PlatformProject;
import com.wisedata.core.mapper.EtlFlowMapper;
import com.wisedata.core.mapper.EtlJobRunMapper;
import com.wisedata.core.project.PlatformProjectService;
import com.wisedata.etl.flow.FlowService;
import com.wisedata.harness.workflow.WorkflowTimelineService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

@Slf4j
@Service
@RequiredArgsConstructor
public class EtlFlowAutoRunService {

    private final FlowService flowService;
    private final PlatformProjectService platformProjectService;
    private final EtlFlowMapper etlFlowMapper;
    private final EtlJobRunMapper etlJobRunMapper;
    private final WorkflowTimelineService workflowTimelineService;

    private final Set<Long> startingFlows = ConcurrentHashMap.newKeySet();

    /**
     * 审批事务已提交且流程已是 APPROVED 后再异步 FULL，避免堵住问数请求。
     */
    @Async("etlRerunExecutor")
    public void scheduleFullAfterAutoApprove(EtlFlowAutoApproveRequestedEvent event) {
        runFullAfterAutoApprove(event);
    }

    /** 问数轮询时补跑：项目已关闭审批、流程已通过、但还没有 FULL 作业。 */
    @Async("etlRerunExecutor")
    public void scheduleFullIfApproved(Long flowId, Long projectId, String triggerBy) {
        if (flowId == null || projectId == null) {
            return;
        }
        runFullAfterAutoApprove(new EtlFlowAutoApproveRequestedEvent(
                this, flowId, null, projectId, triggerBy != null ? triggerBy : "buddy-ask-pipeline"));
    }

    /** 须在 auto-approve 事务提交后调用；流程必须已经是 APPROVED。 */
    public void runFullAfterAutoApprove(EtlFlowAutoApproveRequestedEvent event) {
        if (event.getFlowId() == null || event.getProjectId() == null) {
            return;
        }
        if (!startingFlows.add(event.getFlowId())) {
            log.info("ETL auto FULL already starting flow={}", event.getFlowId());
            return;
        }
        ProjectContext previous = ProjectContextHolder.get();
        PlatformProject project = platformProjectService.requireById(event.getProjectId());
        ProjectContextHolder.set(new ProjectContext(project.getId(), project.getCode()));
        try {
            if (!platformProjectService.isEtlAutoApprove(project.getId())) {
                return;
            }
            flowService.syncFlowStatusFromPublishedApproval(event.getFlowId());
            if (hasActiveOrSuccessfulFullRun(event.getFlowId())) {
                log.info("ETL auto FULL skipped, run already present flow={}", event.getFlowId());
                return;
            }
            String triggerBy = StringUtils.hasText(event.getSubmittedBy())
                    ? event.getSubmittedBy() : "buddy-ask-pipeline";
            EtlJobRun started = flowService.runFullForProjectAutoApprove(event.getFlowId(), triggerBy);
            log.info("ETL auto FULL run started flow={} project={} jobId={}",
                    event.getFlowId(), project.getCode(), started != null ? started.getId() : null);
        } catch (Exception ex) {
            log.error("ETL auto FULL run failed flow={} project={}: {}",
                    event.getFlowId(), project.getCode(), ex.getMessage(), ex);
            markTimelineFailed(event.getFlowId(), ex.getMessage());
        } finally {
            startingFlows.remove(event.getFlowId());
            restoreProjectContext(previous);
        }
    }

    private boolean hasActiveOrSuccessfulFullRun(Long flowId) {
        EtlJobRun latest = etlJobRunMapper.selectOne(new LambdaQueryWrapper<EtlJobRun>()
                .eq(EtlJobRun::getFlowId, flowId)
                .eq(EtlJobRun::getRunMode, RunMode.FULL.name())
                .orderByDesc(EtlJobRun::getId)
                .last("LIMIT 1"));
        if (latest == null || latest.getStatus() == null) {
            return false;
        }
        return JobRunStatus.RUNNING.name().equals(latest.getStatus())
                || JobRunStatus.SUCCESS.name().equals(latest.getStatus())
                || JobRunStatus.PENDING.name().equals(latest.getStatus());
    }

    private void markTimelineFailed(Long flowId, String error) {
        EtlFlow flow = etlFlowMapper.selectById(flowId);
        if (flow == null || !StringUtils.hasText(flow.getSourceSessionKey())) {
            return;
        }
        String summary = "自动全量运行失败" + (StringUtils.hasText(error) ? "：" + error : "");
        workflowTimelineService.updateStep(flow.getSourceSessionKey(), "etl_run", "failed",
                summary, Map.of("flowId", flowId));
    }

    private static void restoreProjectContext(ProjectContext previous) {
        if (previous != null) {
            ProjectContextHolder.set(previous);
        } else {
            ProjectContextHolder.clear();
        }
    }
}
