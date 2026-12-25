package com.wisedata.harness.orchestration;

import com.wisedata.common.event.EtlFlowRunCompletedEvent;

/**
 * ETL FULL 完成后由 server 模块提供实现，Harness 仅负责事件入口。
 */
public interface EtlCompletionResumeHandler {

    void onEtlFlowCompleted(EtlFlowRunCompletedEvent event);
}