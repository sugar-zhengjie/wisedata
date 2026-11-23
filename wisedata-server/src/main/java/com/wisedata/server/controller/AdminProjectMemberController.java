package com.wisedata.server.controller;

import com.wisedata.common.auth.ProjectRole;
import com.wisedata.common.web.R;
import com.wisedata.core.auth.ProjectAuthorizationService;
import com.wisedata.core.auth.ProjectMemberService;
import com.wisedata.core.entity.PlatformProjectMember;
import com.wisedata.core.entity.PlatformUser;
import com.wisedata.core.auth.PlatformUserService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/admin/projects/{projectId}/members")
@RequiredArgsConstructor
public class AdminProjectMemberController {

    private final ProjectMemberService projectMemberService;
    private final PlatformUserService platformUserService;
    private final ProjectAuthorizationService projectAuthorizationService;

    @GetMapping
    public R<List<Map<String, Object>>> list(@PathVariable Long projectId) {
        projectAuthorizationService.assertPlatformAdmin();
        List<Map<String, Object>> rows = new ArrayList<>();
        for (PlatformProjectMember m : projectMemberService.listByProject(projectId)) {
            PlatformUser u = platformUserService.requireById(m.getUserId());
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("memberId", m.getId());
            row.put("userId", u.getId());
            row.put("username", u.getUsername());
            row.put("displayName", u.getDisplayName());
            row.put("roleCode", m.getRoleCode());
            row.put("enabled", m.getEnabled());
            rows.add(row);
        }
        return R.ok(rows);
    }

    @PostMapping
    public R<PlatformProjectMember> add(@PathVariable Long projectId, @RequestBody Map<String, Object> body) {
        projectAuthorizationService.assertPlatformAdmin();
        long userId = Long.parseLong(String.valueOf(body.get("userId")));
        ProjectRole role = ProjectRole.from(String.valueOf(body.get("roleCode")));
        return R.ok(projectMemberService.addOrUpdate(projectId, userId, role));
    }

    @DeleteMapping("/{userId}")
    public R<Void> remove(@PathVariable Long projectId, @PathVariable Long userId) {
        projectAuthorizationService.assertPlatformAdmin();
        projectMemberService.remove(projectId, userId);
        return R.ok(null);
    }
}