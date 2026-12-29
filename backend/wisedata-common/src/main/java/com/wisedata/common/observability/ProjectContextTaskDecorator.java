package com.wisedata.common.observability;

import com.wisedata.common.context.ProjectContext;
import com.wisedata.common.context.ProjectContextHolder;
import org.slf4j.MDC;
import org.springframework.core.task.TaskDecorator;

/**
 * 提交 {@code @Async} 任务时快照 {@link ProjectContextHolder}，在工作线程恢复；
 * 若 MDC 中尚无项目字段则同步写入，便于异步日志与链路一致。
 */
public class ProjectContextTaskDecorator implements TaskDecorator {

    @Override
    public Runnable decorate(Runnable runnable) {
        ProjectContext captured = ProjectContextHolder.get();
        return () -> {
            ProjectContext previous = ProjectContextHolder.get();
            String previousProjectId = MDC.get(RequestMdc.PROJECT_ID);
            String previousProjectCode = MDC.get(RequestMdc.PROJECT_CODE);
            try {
                if (captured != null) {
                    ProjectContextHolder.set(captured);
                    if (MDC.get(RequestMdc.PROJECT_ID) == null && captured.projectId() != null) {
                        RequestMdc.putProject(captured.projectId(), captured.projectCode());
                    }
                }
                runnable.run();
            } finally {
                if (previous != null) {
                    ProjectContextHolder.set(previous);
                } else {
                    ProjectContextHolder.clear();
                }
                if (previousProjectId != null) {
                    MDC.put(RequestMdc.PROJECT_ID, previousProjectId);
                } else {
                    MDC.remove(RequestMdc.PROJECT_ID);
                }
                if (previousProjectCode != null) {
                    MDC.put(RequestMdc.PROJECT_CODE, previousProjectCode);
                } else {
                    MDC.remove(RequestMdc.PROJECT_CODE);
                }
            }
        };
    }
}