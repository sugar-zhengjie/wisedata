package com.wisedata.common.event;

import lombok.Getter;
import org.springframework.context.ApplicationEvent;

/**
 * 审批单已入库；在事务提交后异步写 payload 快照，避免与 decide 争锁。
 */
@Getter
public class GovApprovalCreatedEvent extends ApplicationEvent {

    private final Long approvalId;
    private final String targetType;
    private final Long targetId;
    private final Long projectId;

    public GovApprovalCreatedEvent(Object source, Long approvalId, String targetType,
                                   Long targetId, Long projectId) {
        super(source);
        this.approvalId = approvalId;
        this.targetType = targetType;
        this.targetId = targetId;
        this.projectId = projectId;
    }
}