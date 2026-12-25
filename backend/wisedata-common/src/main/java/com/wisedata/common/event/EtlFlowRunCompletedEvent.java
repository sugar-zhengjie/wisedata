package com.wisedata.common.event;

import com.wisedata.common.context.ProjectContext;
import com.wisedata.common.enums.RunMode;
import lombok.Getter;
import org.springframework.context.ApplicationEvent;

@Getter
public class EtlFlowRunCompletedEvent extends ApplicationEvent {
    private final Long etlJobRunId;
    private final Long flowId;
    private final String sessionKey;
    private final Long outputDatasetId;
    private final RunMode runMode;
    private final boolean success;
    private final String errorMsg;
    /** 失败时的节点 key，便于 Workflow 定位 */
    private final String failedNodeKey;
    /** FULL 完成时请求线程的项目上下文，供 @Async 续跑恢复 */
    private final ProjectContext projectContext;

    public EtlFlowRunCompletedEvent(Object source, Long etlJobRunId, Long flowId, String sessionKey,
                                    Long outputDatasetId, RunMode runMode, boolean success, String errorMsg) {
        this(source, etlJobRunId, flowId, sessionKey, outputDatasetId, runMode, success, errorMsg, null, null);
    }

    public EtlFlowRunCompletedEvent(Object source, Long etlJobRunId, Long flowId, String sessionKey,
                                    Long outputDatasetId, RunMode runMode, boolean success, String errorMsg,
                                    String failedNodeKey) {
        this(source, etlJobRunId, flowId, sessionKey, outputDatasetId, runMode, success, errorMsg, failedNodeKey, null);
    }

    public EtlFlowRunCompletedEvent(Object source, Long etlJobRunId, Long flowId, String sessionKey,
                                    Long outputDatasetId, RunMode runMode, boolean success, String errorMsg,
                                    String failedNodeKey, ProjectContext projectContext) {
        super(source);
        this.etlJobRunId = etlJobRunId;
        this.flowId = flowId;
        this.sessionKey = sessionKey;
        this.outputDatasetId = outputDatasetId;
        this.runMode = runMode;
        this.success = success;
        this.errorMsg = errorMsg;
        this.failedNodeKey = failedNodeKey;
        this.projectContext = projectContext;
    }
}