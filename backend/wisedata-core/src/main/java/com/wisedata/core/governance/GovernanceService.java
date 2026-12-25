package com.wisedata.core.governance;

import com.wisedata.common.auth.ProjectPermission;
import com.wisedata.common.context.ProjectContextHolder;
import com.wisedata.common.enums.SemanticStatus;
import com.wisedata.core.auth.ProjectAuthorizationService;
import com.wisedata.common.exception.BizException;
import com.wisedata.common.web.PageQuery;
import com.wisedata.common.web.PageResult;
import com.wisedata.core.persistence.MapperPage;
import com.wisedata.core.entity.EtlFlow;
import com.wisedata.core.entity.GovApproval;
import com.wisedata.core.entity.SemMetric;
import com.wisedata.common.enums.EtlFlowStatus;
import com.wisedata.core.mapper.EtlFlowMapper;
import com.wisedata.core.mapper.GovApprovalMapper;
import com.wisedata.core.mapper.SemMetricMapper;
import com.wisedata.core.etl.EtlFlowApprovalGate;
import com.wisedata.core.semantic.SemanticService;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

@Slf4j
@Service
@RequiredArgsConstructor
public class GovernanceService {

    private final GovApprovalMapper approvalMapper;
    private final SemMetricMapper metricMapper;
    private final SemanticService semanticService;
    private final EtlFlowApprovalGate etlFlowApprovalGate;
    private final EtlFlowMapper etlFlowMapper;
    private final ProjectAuthorizationService projectAuthorizationService;
    private final ObjectProvider<FlywheelGoldenRegressionTrigger> goldenRegressionTrigger;

    public List<GovApproval> pending() {
        return approvalMapper.selectList(new LambdaQueryWrapper<GovApproval>()
                .eq(GovApproval::getProjectId, ProjectContextHolder.requireProjectId())
                .eq(GovApproval::getStatus, SemanticStatus.PENDING_APPROVAL.name())
                .orderByDesc(GovApproval::getId));
    }

    public PageResult<GovApproval> pagePending(PageQuery query) {
        return pageApprovals(query, "pending");
    }

    /**
     * @param statusFilter pending | decided | approved | rejected，或具体 status 枚举名
     */
    public PageResult<GovApproval> pageApprovals(PageQuery query, String statusFilter) {
        LambdaQueryWrapper<GovApproval> wrapper = new LambdaQueryWrapper<GovApproval>()
                .eq(GovApproval::getProjectId, ProjectContextHolder.requireProjectId());
        applyStatusFilter(wrapper, statusFilter);
        if ("decided".equalsIgnoreCase(statusFilter)) {
            wrapper.orderByDesc(GovApproval::getDecidedAt).orderByDesc(GovApproval::getId);
        } else {
            wrapper.orderByDesc(GovApproval::getId);
        }
        return MapperPage.select(approvalMapper, wrapper, query);
    }

    private void applyStatusFilter(LambdaQueryWrapper<GovApproval> wrapper, String statusFilter) {
        if (!StringUtils.hasText(statusFilter) || "all".equalsIgnoreCase(statusFilter)) {
            return;
        }
        switch (statusFilter.toLowerCase()) {
            case "pending" -> wrapper.eq(GovApproval::getStatus, SemanticStatus.PENDING_APPROVAL.name());
            case "decided" -> wrapper.in(GovApproval::getStatus,
                    SemanticStatus.PUBLISHED.name(), SemanticStatus.REJECTED.name());
            case "approved" -> wrapper.eq(GovApproval::getStatus, SemanticStatus.PUBLISHED.name());
            case "rejected" -> wrapper.eq(GovApproval::getStatus, SemanticStatus.REJECTED.name());
            default -> wrapper.eq(GovApproval::getStatus, statusFilter);
        }
    }

    public GovApproval requireApproval(Long id) {
        GovApproval approval = approvalMapper.selectById(id);
        if (approval == null) {
            throw new BizException("approval not found");
        }
        if (approval.getProjectId() != null
                && !approval.getProjectId().equals(ProjectContextHolder.requireProjectId())) {
            throw new BizException("approval not in current project");
        }
        return approval;
    }

    @Transactional
    public GovApproval decide(Long id, boolean approve, String decidedBy, String comment) {
        projectAuthorizationService.assertPermission(ProjectPermission.GOVERNANCE_DECIDE);
        return applyDecision(id, approve, decidedBy, comment);
    }

    /**
     * 项目开启 ETL 自动审批时由系统调用，跳过治理审批权限校验。
     */
    @Transactional
    public GovApproval decideEtlFlowAuto(Long approvalId, String decidedBy) {
        GovApproval approval = approvalMapper.selectById(approvalId);
        if (approval == null || !"etl_flow".equals(approval.getTargetType())) {
            throw new BizException("etl approval not found");
        }
        if (!SemanticStatus.PENDING_APPROVAL.name().equals(approval.getStatus())) {
            return approval;
        }
        return applyDecision(approvalId, true, decidedBy, "项目已开启 ETL 自动审批");
    }

    private GovApproval applyDecision(Long id, boolean approve, String decidedBy, String comment) {
        GovApproval approval = approvalMapper.selectById(id);
        if (approval == null) {
            throw new BizException("approval not found");
        }
        if (approval.getProjectId() != null
                && !approval.getProjectId().equals(ProjectContextHolder.requireProjectId())) {
            throw new BizException("approval not in current project");
        }
        if (!SemanticStatus.PENDING_APPROVAL.name().equals(approval.getStatus())) {
            log.info("approval decide idempotent id={} status={}", id, approval.getStatus());
            return approval;
        }
        LocalDateTime decidedAt = LocalDateTime.now();
        String newStatus = approve ? SemanticStatus.PUBLISHED.name() : SemanticStatus.REJECTED.name();
        int updated = approvalMapper.update(null, new LambdaUpdateWrapper<GovApproval>()
                .eq(GovApproval::getId, id)
                .eq(GovApproval::getStatus, SemanticStatus.PENDING_APPROVAL.name())
                .set(GovApproval::getStatus, newStatus)
                .set(GovApproval::getDecidedBy, decidedBy)
                .set(GovApproval::getComment, comment)
                .set(GovApproval::getDecidedAt, decidedAt));
        if (updated == 0) {
            GovApproval latest = approvalMapper.selectById(id);
            if (latest != null && !SemanticStatus.PENDING_APPROVAL.name().equals(latest.getStatus())) {
                return latest;
            }
            throw new BizException("approval is no longer pending");
        }
        approval.setStatus(newStatus);
        approval.setDecidedBy(decidedBy);
        approval.setComment(comment);
        approval.setDecidedAt(decidedAt);
        if (approve && "sem_metric".equals(approval.getTargetType())) {
            semanticService.publishMetric(approval.getTargetId());
        }
        if (approve && "sem_dimension".equals(approval.getTargetType())) {
            semanticService.publishDimension(approval.getTargetId());
        }
        if (approve && "etl_flow".equals(approval.getTargetType())) {
            etlFlowApprovalGate.validateForApproval(approval.getTargetId());
            EtlFlow flow = etlFlowMapper.selectById(approval.getTargetId());
            if (flow != null) {
                flow.setStatus(EtlFlowStatus.APPROVED.name());
                flow.setApprovedBy(decidedBy);
                flow.setApprovedAt(LocalDateTime.now());
                etlFlowMapper.updateById(flow);
            }
        }
        if (!approve && "etl_flow".equals(approval.getTargetType())) {
            EtlFlow flow = etlFlowMapper.selectById(approval.getTargetId());
            if (flow != null) {
                flow.setStatus(EtlFlowStatus.REJECTED.name());
                etlFlowMapper.updateById(flow);
            }
        }
        if (approve && ("sem_metric".equals(approval.getTargetType()) || "etl_flow".equals(approval.getTargetType()))) {
            goldenRegressionTrigger.ifAvailable(t -> t.enqueueAfterApprove(approval, decidedBy));
        }
        return approval;
    }

    public Map<String, Object> validateMetrics() {
        List<SemMetric> drafts = metricMapper.selectList(new LambdaQueryWrapper<SemMetric>()
                .eq(SemMetric::getStatus, SemanticStatus.DRAFT.name()));
        List<String> conflicts = new ArrayList<>();
        Map<String, Long> seen = new HashMap<>();
        for (SemMetric m : drafts) {
            if (seen.containsKey(m.getCode())) {
                conflicts.add("duplicate draft code: " + m.getCode());
            }
            seen.put(m.getCode(), m.getId());
            if (m.getFormula() == null || m.getFormula().isBlank()) {
                conflicts.add("empty formula: " + m.getCode());
            }
        }
        return Map.of("conflictCount", conflicts.size(), "conflicts", conflicts);
    }
}