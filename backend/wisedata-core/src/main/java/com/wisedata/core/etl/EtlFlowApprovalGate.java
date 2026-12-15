package com.wisedata.core.etl;

/**
 * ETL 流程图在提交/审批/全量运行前的校验门禁（由 etl-agent 实现）。
 */
public interface EtlFlowApprovalGate {

    /**
     * 校验流程图是否满足提交或审批通过条件，不通过时抛出 BizException（中文原因）。
     */
    void validateForApproval(Long flowId);

    /**
     * 全量运行前的附加校验（可与审批校验相同或更严格）。
     */
    default void validateForFullRun(Long flowId) {
        validateForApproval(flowId);
    }
}