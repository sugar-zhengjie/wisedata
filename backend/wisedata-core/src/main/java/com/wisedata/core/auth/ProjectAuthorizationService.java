package com.wisedata.core.auth;

import com.wisedata.common.auth.ProjectRole;
import com.wisedata.common.auth.ProjectRolePermissions;
import com.wisedata.common.context.ProjectAuthContext;
import com.wisedata.common.context.ProjectAuthContextHolder;
import com.wisedata.common.context.ProjectContextHolder;
import com.wisedata.common.context.UserContextHolder;
import com.wisedata.common.exception.BizException;
import com.wisedata.core.entity.PlatformProjectMember;
import com.wisedata.core.mapper.PlatformProjectMemberMapper;
import com.wisedata.core.project.UserProjectAccessService;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.Set;

@Service
@RequiredArgsConstructor
public class ProjectAuthorizationService {

    private final PlatformProjectMemberMapper memberMapper;
    private final SysIamService sysIamService;
    private final UserProjectAccessService userProjectAccessService;

    public void loadProjectAuthContext(long projectId) {
        if (UserContextHolder.get() == null) {
            ProjectAuthContextHolder.set(new ProjectAuthContext("API_KEY", Set.of(
                    com.wisedata.common.auth.ProjectPermission.GOVERNANCE_DECIDE,
                    com.wisedata.common.auth.ProjectPermission.ETL_WRITE,
                    com.wisedata.common.auth.ProjectPermission.ETL_SUBMIT,
                    com.wisedata.common.auth.ProjectPermission.ETL_RUN_FULL,
                    com.wisedata.common.auth.ProjectPermission.ETL_RUN_PREVIEW,
                    com.wisedata.common.auth.ProjectPermission.SEMANTIC_WRITE,
                    com.wisedata.common.auth.ProjectPermission.KNOWLEDGE_WRITE,
                    com.wisedata.common.auth.ProjectPermission.WAREHOUSE_ALTER_SCHEMA,
                    com.wisedata.common.auth.ProjectPermission.GRAPH_EDIT)));
            return;
        }
        if (UserContextHolder.isPlatformAdmin()) {
            ProjectAuthContextHolder.set(new ProjectAuthContext(ProjectRole.OWNER.name(),
                    ProjectRolePermissions.permissionsFor(ProjectRole.OWNER)));
            return;
        }
        Long userId = UserContextHolder.requireUserId();
        PlatformProjectMember member = memberMapper.selectOne(new LambdaQueryWrapper<PlatformProjectMember>()
                .eq(PlatformProjectMember::getProjectId, projectId)
                .eq(PlatformProjectMember::getUserId, userId)
                .eq(PlatformProjectMember::getEnabled, true));
        if (member == null) {
            var extra = sysIamService.resolvePermissions(userId, projectId, null, false);
            ProjectAuthContextHolder.set(new ProjectAuthContext(
                    ProjectRole.VIEWER.name(),
                    extra.isEmpty() ? Set.of() : extra));
            return;
        }
        String roleCode = member.getRoleCode();
        Set<String> perms = sysIamService.resolvePermissions(userId, projectId, roleCode, false);
        if (perms.isEmpty()) {
            perms = sysIamService.fallbackEnumPermissions(roleCode);
        }
        String primary = sysIamService.resolvePrimaryRoleCode(userId, projectId, roleCode, false);
        ProjectAuthContextHolder.set(new ProjectAuthContext(primary, perms));
    }

    public boolean canAccessProject(long projectId) {
        if (UserContextHolder.get() == null) {
            return true;
        }
        Long userId = UserContextHolder.requireUserId();
        return userProjectAccessService.canAccess(userId, projectId, UserContextHolder.isPlatformAdmin());
    }

    public void assertCanAccessProject(long projectId) {
        if (!canAccessProject(projectId)) {
            throw new BizException("no access to project id=" + projectId);
        }
    }

    public void assertPermission(String permission) {
        if (UserContextHolder.get() == null) {
            return;
        }
        if (UserContextHolder.isPlatformAdmin()) {
            return;
        }
        if (!ProjectAuthContextHolder.hasPermission(permission)) {
            throw new BizException("permission denied: " + permission);
        }
    }

    public void assertPlatformAdmin() {
        if (UserContextHolder.get() == null) {
            throw new BizException("login required");
        }
        if (!UserContextHolder.isPlatformAdmin()) {
            throw new BizException("platform admin required");
        }
    }

    public void assertProjectAdmin() {
        if (UserContextHolder.isPlatformAdmin()) {
            return;
        }
        ProjectAuthContext ctx = ProjectAuthContextHolder.get();
        if (ctx != null && ProjectRole.OWNER.name().equals(ctx.roleCode())) {
            return;
        }
        throw new BizException("project owner or platform admin required");
    }

    public long currentProjectId() {
        return ProjectContextHolder.requireProjectId();
    }
}