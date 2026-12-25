package com.wisedata.common.event;

import lombok.Getter;
import org.springframework.context.ApplicationEvent;

/**
 * ETL 已提交审批且项目开启自动审批时发布；在事务提交后触发自动通过与 FULL 运行。
 */
@Getter
public class EtlFlowAutoApproveRequestedEvent extends ApplicationEvent {

    private final Long flowId;
    private final Long approvalId;
    private final Long projectId;
    private final String submittedBy;

    public EtlFlowAutoApproveRequestedEvent(Object source, Long flowId, Long approvalId,
                                            Long projectId, String submittedBy) {
        super(source);
        this.flowId = flowId;
        this.approvalId = approvalId;
        this.projectId = projectId;
        this.submittedBy = submittedBy;
    }
}