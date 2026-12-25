package com.wisedata.server.controller;

import com.wisedata.common.web.PageQuery;
import com.wisedata.common.web.PageResult;
import com.wisedata.common.web.R;
import com.wisedata.core.auth.PlatformUserService;
import com.wisedata.core.auth.ProjectAuthorizationService;
import com.wisedata.core.entity.PlatformUser;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/admin/users")
@RequiredArgsConstructor
public class AdminUserController {

    private final PlatformUserService platformUserService;
    private final ProjectAuthorizationService projectAuthorizationService;

    @GetMapping
    public R<PageResult<PlatformUser>> list(@RequestParam(defaultValue = "1") Long page,
                                            @RequestParam(defaultValue = "20") Long size) {
        projectAuthorizationService.assertPlatformAdmin();
        PageResult<PlatformUser> result = platformUserService.page(PageQuery.of(page, size));
        result.getRecords().forEach(u -> u.setPasswordHash(null));
        return R.ok(result);
    }

    @PostMapping
    public R<PlatformUser> create(@RequestBody Map<String, Object> body) {
        projectAuthorizationService.assertPlatformAdmin();
        String username = String.valueOf(body.get("username"));
        String password = String.valueOf(body.get("password"));
        String displayName = body.get("displayName") != null ? String.valueOf(body.get("displayName")) : username;
        boolean platformAdmin = Boolean.TRUE.equals(body.get("platformAdmin"));
        PlatformUser created = platformUserService.createUser(username, password, displayName, platformAdmin);
        created.setPasswordHash(null);
        return R.ok(created);
    }

    @PostMapping("/{id}/reset-password")
    public R<Void> resetPassword(@PathVariable Long id, @RequestBody Map<String, String> body) {
        projectAuthorizationService.assertPlatformAdmin();
        platformUserService.resetPassword(id, body.get("password"));
        return R.ok(null);
    }

    @PostMapping("/{id}/enabled")
    public R<PlatformUser> setEnabled(@PathVariable Long id, @RequestParam boolean enabled) {
        projectAuthorizationService.assertPlatformAdmin();
        PlatformUser user = platformUserService.setEnabled(id, enabled);
        user.setPasswordHash(null);
        return R.ok(user);
    }

    @PutMapping("/{id}")
    public R<PlatformUser> update(@PathVariable Long id, @RequestBody Map<String, Object> body) {
        projectAuthorizationService.assertPlatformAdmin();
        String displayName = body.get("displayName") != null ? String.valueOf(body.get("displayName")) : null;
        Boolean platformAdmin = body.containsKey("platformAdmin") ? Boolean.TRUE.equals(body.get("platformAdmin")) : null;
        Boolean enabled = body.containsKey("enabled") ? Boolean.TRUE.equals(body.get("enabled")) : null;
        String password = body.get("password") != null ? String.valueOf(body.get("password")) : null;
        if (password != null && password.isBlank()) {
            password = null;
        }
        PlatformUser user = platformUserService.updateUser(id, displayName, platformAdmin, enabled, password);
        user.setPasswordHash(null);
        return R.ok(user);
    }

    @DeleteMapping("/{id}")
    public R<Void> delete(@PathVariable Long id) {
        projectAuthorizationService.assertPlatformAdmin();
        platformUserService.deleteUser(id);
        return R.ok(null);
    }
}