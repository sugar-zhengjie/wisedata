package com.wisedata.server.controller;

import com.wisedata.common.web.PageQuery;
import com.wisedata.common.web.PageResult;
import com.wisedata.common.web.R;
import com.wisedata.core.auth.IamCatalogSeeder;
import com.wisedata.core.auth.ProjectAuthorizationService;
import com.wisedata.core.auth.SysIamService;
import com.wisedata.core.entity.SysMenu;
import com.wisedata.core.entity.SysRole;
import com.wisedata.core.entity.SysUserRole;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/admin/iam")
@RequiredArgsConstructor
public class AdminIamController {

    private final SysIamService sysIamService;
    private final ProjectAuthorizationService projectAuthorizationService;

    @GetMapping("/permissions")
    public R<List<String>> permissionCatalog() {
        projectAuthorizationService.assertPlatformAdmin();
        return R.ok(IamCatalogSeeder.allPermissionCodes());
    }

    @GetMapping("/roles")
    public R<PageResult<SysRole>> listRoles(@RequestParam(required = false) String scope,
                                            @RequestParam(defaultValue = "1") Long page,
                                            @RequestParam(defaultValue = "20") Long size) {
        projectAuthorizationService.assertPlatformAdmin();
        return R.ok(sysIamService.pageRoles(scope, PageQuery.of(page, size)));
    }

    @PostMapping("/roles")
    public R<SysRole> createRole(@RequestBody SysRole role) {
        projectAuthorizationService.assertPlatformAdmin();
        return R.ok(sysIamService.saveRole(role));
    }

    @PutMapping("/roles/{id}")
    public R<SysRole> updateRole(@PathVariable Long id, @RequestBody SysRole role) {
        projectAuthorizationService.assertPlatformAdmin();
        role.setId(id);
        return R.ok(sysIamService.saveRole(role));
    }

    @GetMapping("/roles/{id}/menus")
    public R<List<Long>> roleMenus(@PathVariable Long id) {
        projectAuthorizationService.assertPlatformAdmin();
        return R.ok(sysIamService.getRoleMenuIds(id));
    }

    @PutMapping("/roles/{id}/menus")
    public R<Void> setRoleMenus(@PathVariable Long id, @RequestBody Map<String, List<Long>> body) {
        projectAuthorizationService.assertPlatformAdmin();
        sysIamService.setRoleMenus(id, body.get("menuIds"));
        return R.ok(null);
    }

    @GetMapping("/roles/{id}/permissions")
    public R<List<String>> rolePermissions(@PathVariable Long id) {
        projectAuthorizationService.assertPlatformAdmin();
        return R.ok(sysIamService.getRolePermissionCodes(id));
    }

    @PutMapping("/roles/{id}/permissions")
    public R<Void> setRolePermissions(@PathVariable Long id, @RequestBody Map<String, List<String>> body) {
        projectAuthorizationService.assertPlatformAdmin();
        sysIamService.setRolePermissions(id, body.get("permissionCodes"));
        return R.ok(null);
    }

    @GetMapping("/menus")
    public R<List<Map<String, Object>>> menuTree() {
        projectAuthorizationService.assertPlatformAdmin();
        return R.ok(sysIamService.menusForUser(null, 0L, null, true));
    }

    @GetMapping("/menus/flat")
    public R<PageResult<SysMenu>> menusFlat(@RequestParam(defaultValue = "1") Long page,
                                            @RequestParam(defaultValue = "20") Long size) {
        projectAuthorizationService.assertPlatformAdmin();
        return R.ok(sysIamService.pageMenusFlat(PageQuery.of(page, size)));
    }

    @PostMapping("/menus")
    public R<SysMenu> createMenu(@RequestBody SysMenu menu) {
        projectAuthorizationService.assertPlatformAdmin();
        return R.ok(sysIamService.saveMenu(menu));
    }

    @PutMapping("/menus/{id}")
    public R<SysMenu> updateMenu(@PathVariable Long id, @RequestBody SysMenu menu) {
        projectAuthorizationService.assertPlatformAdmin();
        menu.setId(id);
        return R.ok(sysIamService.saveMenu(menu));
    }

    @GetMapping("/assignments")
    public R<PageResult<Map<String, Object>>> assignments(
            @RequestParam(required = false) Long userId,
            @RequestParam(required = false) Long projectId,
            @RequestParam(defaultValue = "1") Long page,
            @RequestParam(defaultValue = "20") Long size) {
        projectAuthorizationService.assertPlatformAdmin();
        return R.ok(sysIamService.pageAssignments(userId, projectId, PageQuery.of(page, size)));
    }

    @PostMapping("/assignments")
    public R<Map<String, Object>> assign(@RequestBody Map<String, Object> body) {
        projectAuthorizationService.assertPlatformAdmin();
        long userId = ((Number) body.get("userId")).longValue();
        long roleId = ((Number) body.get("roleId")).longValue();
        Long projectId = body.get("projectId") == null ? null : ((Number) body.get("projectId")).longValue();
        SysUserRole ur = sysIamService.assignUserRole(userId, roleId, projectId);
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("id", ur.getId());
        out.put("userId", ur.getUserId());
        out.put("roleId", ur.getRoleId());
        out.put("projectId", ur.getProjectId());
        return R.ok(out);
    }

    @DeleteMapping("/assignments/{id}")
    public R<Void> removeAssignment(@PathVariable Long id) {
        projectAuthorizationService.assertPlatformAdmin();
        sysIamService.removeAssignment(id);
        return R.ok(null);
    }
}