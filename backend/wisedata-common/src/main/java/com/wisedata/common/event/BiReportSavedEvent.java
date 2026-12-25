package com.wisedata.common.event;

import com.wisedata.common.context.ProjectContext;
import lombok.Getter;
import org.springframework.context.ApplicationEvent;

/**
 * 问数结果写入 BI 报表后发布，用于自动生成看板。
 */
@Getter
public class BiReportSavedEvent extends ApplicationEvent {

    private final String sessionKey;
    private final Long reportId;
    private final String question;
    private final Long workflowRunId;
    private final ProjectContext projectContext;

    public BiReportSavedEvent(Object source, String sessionKey, Long reportId, String question) {
        this(source, sessionKey, reportId, question, null, null);
    }

    public BiReportSavedEvent(Object source, String sessionKey, Long reportId, String question, Long workflowRunId) {
        this(source, sessionKey, reportId, question, workflowRunId, null);
    }

    public BiReportSavedEvent(Object source, String sessionKey, Long reportId, String question,
                              Long workflowRunId, ProjectContext projectContext) {
        super(source);
        this.sessionKey = sessionKey;
        this.reportId = reportId;
        this.question = question;
        this.workflowRunId = workflowRunId;
        this.projectContext = projectContext;
    }
}