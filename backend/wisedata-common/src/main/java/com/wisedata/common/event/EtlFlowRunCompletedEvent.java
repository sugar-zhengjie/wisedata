package com.wisedata.common.event;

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

    public EtlFlowRunCompletedEvent(Object source, Long etlJobRunId, Long flowId, String sessionKey,
                                    Long outputDatasetId, RunMode runMode, boolean success, String errorMsg) {
        super(source);
        this.etlJobRunId = etlJobRunId;
        this.flowId = flowId;
        this.sessionKey = sessionKey;
        this.outputDatasetId = outputDatasetId;
        this.runMode = runMode;
        this.success = success;
        this.errorMsg = errorMsg;
    }
}