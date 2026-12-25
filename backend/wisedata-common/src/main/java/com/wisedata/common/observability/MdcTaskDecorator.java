package com.wisedata.common.observability;

import com.wisedata.common.context.ProjectContext;
import com.wisedata.common.context.ProjectContextHolder;
import org.slf4j.MDC;
import org.springframework.core.task.TaskDecorator;

import java.util.Map;

/** 将提交异步任务时的 MDC（及项目上下文）复制到工作线程。 */
public class MdcTaskDecorator implements TaskDecorator {

    @Override
    public Runnable decorate(Runnable runnable) {
        Map<String, String> context = MDC.getCopyOfContextMap();
        ProjectContext projectContext = projectFromMdc(context);
        return () -> {
            Map<String, String> previousMdc = MDC.getCopyOfContextMap();
            ProjectContext previousProject = ProjectContextHolder.get();
            try {
                if (context != null) {
                    MDC.setContextMap(context);
                } else {
                    MDC.clear();
                }
                if (projectContext != null) {
                    ProjectContextHolder.set(projectContext);
                }
                runnable.run();
            } finally {
                if (previousMdc != null) {
                    MDC.setContextMap(previousMdc);
                } else {
                    MDC.clear();
                }
                if (previousProject != null) {
                    ProjectContextHolder.set(previousProject);
                } else {
                    ProjectContextHolder.clear();
                }
            }
        };
    }

    private static ProjectContext projectFromMdc(Map<String, String> mdc) {
        if (mdc == null) {
            return null;
        }
        String id = mdc.get(RequestMdc.PROJECT_ID);
        if (id == null || id.isBlank()) {
            return null;
        }
        try {
            long projectId = Long.parseLong(id.trim());
            String code = mdc.get(RequestMdc.PROJECT_CODE);
            return new ProjectContext(projectId, code != null ? code : "");
        } catch (NumberFormatException ignored) {
            return null;
        }
    }
}