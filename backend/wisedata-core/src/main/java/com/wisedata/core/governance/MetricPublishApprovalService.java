package com.wisedata.core.governance;

import com.wisedata.common.enums.SemanticStatus;
import com.wisedata.common.exception.BizException;
import com.wisedata.core.config.GovernanceProperties;
import com.wisedata.core.entity.GovApproval;
import com.wisedata.core.entity.SemMetric;
import com.wisedata.core.semantic.MetricModelValidator;
import com.wisedata.core.semantic.SemanticService;
import com.wisedata.core.mapper.SemMetricMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class MetricPublishApprovalService {

    private final GovernanceProperties governanceProperties;
    private final SemanticService semanticService;
    private final SemMetricMapper metricMapper;
    private final MetricModelValidator metricModelValidator;

    public Object publishOrSubmit(Long metricId, String submittedBy) {
        SemMetric metric = metricMapper.selectById(metricId);
        if (metric == null) {
            throw new BizException("指标不存在");
        }
        if (SemanticStatus.PUBLISHED.name().equals(metric.getStatus())) {
            throw new BizException("指标已发布");
        }
        if (SemanticStatus.PENDING_APPROVAL.name().equals(metric.getStatus())) {
            throw new BizException("指标已在审批中，请到治理审批处理");
        }
        semanticService.inheritDomainFromSourceDataset(metric);
        metricModelValidator.validateForPublish(metric);
        if (governanceProperties.isMetricPublishApproval()) {
            GovApproval approval = semanticService.submitForApproval("sem_metric", metricId, submittedBy);
            return approval;
        }
        return semanticService.publishMetric(metricId);
    }
}