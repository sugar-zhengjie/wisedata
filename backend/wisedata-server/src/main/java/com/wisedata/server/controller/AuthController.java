package com.wisedata.server.controller;

import com.wisedata.common.web.PageQuery;
import com.wisedata.common.web.PageResult;
import com.wisedata.common.web.R;
import com.wisedata.core.auth.PlatformUserService;
import com.wisedata.core.entity.PlatformUser;
import com.wisedata.common.context.ProjectAuthContextHolder;
import com.wisedata.common.context.ProjectContextHolder;
import com.wisedata.common.context.UserContextHolder;
import com.wisedata.core.auth.ProjectAuthorizationService;
import com.wisedata.core.auth.SysIamService;
import com.wisedata.core.entity.PlatformProject;
import com.wisedata.core.entity.PlatformProjectMember;
import com.wisedata.core.mapper.PlatformProjectMemberMapper;
import com.wisedata.core.project.UserProjectAccessService;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.wisedata.server.auth.JwtTokenService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/auth")
@RequiredArgsConstructor
public class AuthController {

    private final PlatformUserService platformUserService;
    private final JwtTokenService jwtTokenService;
    private final ProjectAuthorizationService projectAuthorizationService;
    private final SysIamService sysIamService;
    private final PlatformProjectMemberMapper memberMapper;
    private final UserProjectAccessService userProjectAccessService;

    @PostMapping("/login")
    public R<Map<String, Object>> login(@RequestBody Map<String, String> body) {
        String username = body.get("username");
        String password = body.get("password");
        PlatformUser user = platformUserService.authenticate(username, password);
        String token = jwtTokenService.issueToken(user);
        List<PlatformProject> accessible = userProjectAccessService.listAccessible(
                user.getId(), Boolean.TRUE.equals(user.getPlatformAdmin()));
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("token", token);
        payload.put("user", toUserView(user));
        payload.put("projects", accessible.stream().map(p -> {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("id", p.getId());
            m.put("code", p.getCode());
            m.put("name", p.getName());
            return m;
        }).toList());
        return R.ok(payload);
    }

    @GetMapping("/capabilities")
    public R<Map<String, Object>> capabilities() {
        if (UserContextHolder.get() == null) {
            return R.ok(Map.of("authenticated", false));
        }
        projectAuthorizationService.loadProjectAuthContext(ProjectContextHolder.requireProjectId());
        var ctx = ProjectAuthContextHolder.get();
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("authenticated", true);
        m.put("platformAdmin", UserContextHolder.isPlatformAdmin());
        m.put("projectId", ProjectContextHolder.requireProjectId());
        var pc = ProjectContextHolder.get();
        if (pc != null) {
            m.put("projectCode", pc.projectCode());
        }
        if (ctx != null) {
            m.put("role", ctx.roleCode());
            m.put("permissions", ctx.permissions());
        }
        return R.ok(m);
    }

    @GetMapping("/menus")
    public R<Map<String, Object>> menus() {
        if (UserContextHolder.get() == null) {
            return R.ok(Map.of("menus", List.of()));
        }
        long projectId = ProjectContextHolder.requireProjectId();
        boolean platformAdmin = UserContextHolder.isPlatformAdmin();
        Long userId = UserContextHolder.requireUserId();
        String memberRole = null;
        if (!platformAdmin) {
            PlatformProjectMember member = memberMapper.selectOne(new LambdaQueryWrapper<PlatformProjectMember>()
                    .eq(PlatformProjectMember::getProjectId, projectId)
                    .eq(PlatformProjectMember::getUserId, userId)
                    .eq(PlatformProjectMember::getEnabled, true));
            if (member != null) {
                memberRole = member.getRoleCode();
            }
        }
        var menuTree = sysIamService.menusForUser(userId, projectId, memberRole, platformAdmin);
        return R.ok(Map.of("menus", menuTree));
    }

    @GetMapping("/projects")
    public R<PageResult<Map<String, Object>>> myProjects(@RequestParam(defaultValue = "1") Long page,
                                                         @RequestParam(defaultValue = "20") Long size) {
        if (UserContextHolder.get() == null) {
            return R.ok(PageResult.of(0, page, size, List.of()));
        }
        long userId = UserContextHolder.requireUserId();
        boolean admin = UserContextHolder.isPlatformAdmin();
        PageResult<PlatformProject> projects = userProjectAccessService.pageAccessible(userId, admin, PageQuery.of(page, size));
        List<Map<String, Object>> views = projects.getRecords().stream().map(p -> {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("id", p.getId());
            m.put("code", p.getCode());
            m.put("name", p.getName());
            m.put("remark", p.getRemark());
            return m;
        }).toList();
        return R.ok(PageResult.of(projects.getTotal(), projects.getPage(), projects.getSize(), views));
    }

    @GetMapping("/me")
    public R<Map<String, Object>> me() {
        if (UserContextHolder.get() == null) {
            return R.ok(Map.of("authenticated", false));
        }
        PlatformUser user = platformUserService.requireById(UserContextHolder.requireUserId());
        Map<String, Object> view = toUserView(user);
        view.put("authenticated", true);
        return R.ok(view);
    }

    private static Map<String, Object> toUserView(PlatformUser user) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", user.getId());
        m.put("username", user.getUsername());
        m.put("displayName", user.getDisplayName());
        m.put("platformAdmin", Boolean.TRUE.equals(user.getPlatformAdmin()));
        m.put("enabled", Boolean.TRUE.equals(user.getEnabled()));
        return m;
    }
}