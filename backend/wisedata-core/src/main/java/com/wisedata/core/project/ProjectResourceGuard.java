package com.wisedata.core.project;

import com.wisedata.common.context.ProjectContextHolder;
import com.wisedata.common.exception.BizException;

/** 校验业务行属于当前请求项目（X-Project-Code）。 */
public final class ProjectResourceGuard {

    private ProjectResourceGuard() {
    }

    public static void assertSameProject(Long resourceProjectId, String resourceLabel) {
        long expected = ProjectContextHolder.requireProjectId();
        Long actual = resourceProjectId;
        if (actual == null) {
            actual = ProjectContextHolder.DEFAULT_PROJECT_ID;
        }
        if (actual != expected) {
            throw new BizException(resourceLabel + " 不属于当前项目");
        }
    }
}