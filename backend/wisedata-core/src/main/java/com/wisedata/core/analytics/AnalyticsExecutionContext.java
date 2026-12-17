package com.wisedata.core.analytics;

import com.wisedata.common.context.ProjectAuthContextHolder;
import com.wisedata.common.context.ProjectContext;
import com.wisedata.common.context.ProjectContextHolder;
import com.wisedata.common.context.UserContext;
import com.wisedata.common.context.UserContextHolder;
import com.wisedata.core.auth.ProjectAuthorizationService;
import com.wisedata.core.entity.PlatformProject;
import com.wisedata.core.mapper.PlatformProjectMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.function.Supplier;

@Component
@RequiredArgsConstructor
public class AnalyticsExecutionContext {

    private final ProjectAuthorizationService projectAuthorizationService;
    private final PlatformProjectMapper projectMapper;

    public <T> T runWithPrincipal(Long projectId, Long userId, String roleCode, Supplier<T> action) {
        PlatformProject project = projectMapper.selectById(projectId);
        String code = project != null && project.getCode() != null
                ? project.getCode()
                : ProjectContextHolder.DEFAULT_PROJECT_CODE;
        ProjectContextHolder.set(new ProjectContext(projectId, code));
        UserContext previousUser = UserContextHolder.get();
        var previousAuth = ProjectAuthContextHolder.get();
        try {
            if (userId != null) {
                UserContextHolder.set(new UserContext(userId, "schedule:" + userId, false));
                projectAuthorizationService.loadProjectAuthContext(projectId);
            } else if (roleCode != null && !roleCode.isBlank()) {
                projectAuthorizationService.loadProjectAuthContext(projectId);
                if (ProjectAuthContextHolder.get() == null
                        || !roleCode.equalsIgnoreCase(ProjectAuthContextHolder.get().roleCode())) {
                    com.wisedata.common.auth.ProjectRole role = com.wisedata.common.auth.ProjectRole.from(roleCode);
                    ProjectAuthContextHolder.set(new com.wisedata.common.context.ProjectAuthContext(
                            role.name(),
                            com.wisedata.common.auth.ProjectRolePermissions.permissionsFor(role)));
                }
            }
            return action.get();
        } finally {
            if (previousUser != null) {
                UserContextHolder.set(previousUser);
            } else {
                UserContextHolder.clear();
            }
            if (previousAuth != null) {
                ProjectAuthContextHolder.set(previousAuth);
            } else {
                ProjectAuthContextHolder.clear();
            }
            ProjectContextHolder.clear();
        }
    }

    public void runWithPrincipal(Long projectId, Long userId, String roleCode, Runnable action) {
        runWithPrincipal(projectId, userId, roleCode, () -> {
            action.run();
            return null;
        });
    }
}