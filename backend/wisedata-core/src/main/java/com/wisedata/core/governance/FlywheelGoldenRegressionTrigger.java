package com.wisedata.core.governance;

import com.wisedata.core.entity.GovApproval;

/** 治理审批通过后触发 DSL Golden 回归（server 实现）。 */
public interface FlywheelGoldenRegressionTrigger {

    void enqueueAfterApprove(GovApproval approval, String decidedBy);

    void enqueueProjectEval(long projectId, String refType, Long refId, String triggerBy);
}