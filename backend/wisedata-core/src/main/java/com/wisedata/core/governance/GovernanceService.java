package com.wisedata.core.governance;

import com.wisedata.common.auth.ProjectPermission;
import com.wisedata.common.context.ProjectContextHolder;
import com.wisedata.common.enums.SemanticStatus;
import com.wisedata.core.auth.ProjectAuthorizationService;
import com.wisedata.common.exception.BizException;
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
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

@Service
@RequiredArgsConstructor
public class GovernanceService {

    private final GovApprovalMapper approvalMapper;
    private final SemMetricMapper metricMapper;
    private final SemanticService semanticService;
    private final EtlFlowApprovalGate etlFlowApprovalGate;
    private final EtlFlowMapper etlFlowMapper;
    private final ProjectAuthorizationService projectAuthorizationService;

    public List<GovApproval> pending() {
        return approvalMapper.selectList(new LambdaQueryWrapper<GovApproval>()
                .eq(GovApproval::getProjectId, ProjectContextHolder.requireProjectId())
                .eq(GovApproval::getStatus, SemanticStatus.PENDING_APPROVAL.name())
                .orderByDesc(GovApproval::getId));
    }

    public GovApproval decide(Long id, boolean approve, String decidedBy, String comment) {
        projectAuthorizationService.assertPermission(ProjectPermission.GOVERNANCE_DECIDE);
        GovApproval approval = approvalMapper.selectById(id);
        if (approval == null) {
            throw new BizException("approval not found");
        }
        approval.setStatus(approve ? SemanticStatus.PUBLISHED.name() : SemanticStatus.REJECTED.name());
        approval.setDecidedBy(decidedBy);
        approval.setComment(comment);
        approval.setDecidedAt(LocalDateTime.now());
        approvalMapper.updateById(approval);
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