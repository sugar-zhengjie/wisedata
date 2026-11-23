package com.wisedata.server.controller;

import com.wisedata.common.web.R;
import com.wisedata.core.auth.PlatformUserService;
import com.wisedata.core.entity.PlatformUser;
import com.wisedata.common.context.ProjectAuthContextHolder;
import com.wisedata.common.context.ProjectContextHolder;
import com.wisedata.common.context.UserContextHolder;
import com.wisedata.core.auth.ProjectAuthorizationService;
import com.wisedata.server.auth.JwtTokenService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.LinkedHashMap;
import java.util.Map;

@RestController
@RequestMapping("/api/auth")
@RequiredArgsConstructor
public class AuthController {

    private final PlatformUserService platformUserService;
    private final JwtTokenService jwtTokenService;
    private final ProjectAuthorizationService projectAuthorizationService;

    @PostMapping("/login")
    public R<Map<String, Object>> login(@RequestBody Map<String, String> body) {
        String username = body.get("username");
        String password = body.get("password");
        PlatformUser user = platformUserService.authenticate(username, password);
        String token = jwtTokenService.issueToken(user);
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("token", token);
        payload.put("user", toUserView(user));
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