package com.wisedata.core.auth;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.wisedata.common.auth.ProjectRole;
import com.wisedata.common.auth.ProjectRolePermissions;
import com.wisedata.common.exception.BizException;
import com.wisedata.common.web.PageQuery;
import com.wisedata.common.web.PageResult;
import com.wisedata.core.persistence.MapperPage;
import com.wisedata.core.entity.SysMenu;
import com.wisedata.core.entity.SysRole;
import com.wisedata.core.entity.SysRoleMenu;
import com.wisedata.core.entity.SysRolePermission;
import com.wisedata.core.entity.SysUserRole;
import com.wisedata.core.mapper.SysMenuMapper;
import com.wisedata.core.mapper.SysRoleMapper;
import com.wisedata.core.mapper.SysRoleMenuMapper;
import com.wisedata.core.mapper.SysRolePermissionMapper;
import com.wisedata.core.mapper.SysUserRoleMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class SysIamService {

    private final IamCatalogSeeder catalogSeeder;
    private final SysMenuMapper menuMapper;
    private final SysRoleMapper roleMapper;
    private final SysRoleMenuMapper roleMenuMapper;
    private final SysRolePermissionMapper rolePermissionMapper;
    private final SysUserRoleMapper userRoleMapper;
    private final ProjectMemberService projectMemberService;

    public void ensureCatalog() {
        catalogSeeder.seedIfEmpty();
    }

    public List<SysRole> listRoles(String scope) {
        ensureCatalog();
        LambdaQueryWrapper<SysRole> q = new LambdaQueryWrapper<SysRole>().eq(SysRole::getEnabled, true)
                .orderByAsc(SysRole::getId);
        if (StringUtils.hasText(scope)) {
            q.eq(SysRole::getRoleScope, scope.toUpperCase());
        }
        return roleMapper.selectList(q);
    }

    public PageResult<SysRole> pageRoles(String scope, PageQuery query) {
        ensureCatalog();
        LambdaQueryWrapper<SysRole> q = new LambdaQueryWrapper<SysRole>().eq(SysRole::getEnabled, true)
                .orderByAsc(SysRole::getId);
        if (StringUtils.hasText(scope)) {
            q.eq(SysRole::getRoleScope, scope.toUpperCase());
        }
        return MapperPage.select(roleMapper, q, query);
    }

    @Transactional
    public SysRole saveRole(SysRole role) {
        ensureCatalog();
        if (!StringUtils.hasText(role.getCode()) || !StringUtils.hasText(role.getName())) {
            throw new BizException("role code and name required");
        }
        role.setCode(role.getCode().trim().toUpperCase());
        if (role.getId() == null) {
            Long dup = roleMapper.selectCount(new LambdaQueryWrapper<SysRole>().eq(SysRole::getCode, role.getCode()));
            if (dup != null && dup > 0) {
                throw new BizException("role code exists: " + role.getCode());
            }
            role.setSystemBuiltin(false);
            if (role.getRoleScope() == null) {
                role.setRoleScope("PROJECT");
            }
            role.setEnabled(true);
            roleMapper.insert(role);
            return role;
        }
        SysRole existing = roleMapper.selectById(role.getId());
        if (existing == null) {
            throw new BizException("role not found");
        }
        if (Boolean.TRUE.equals(existing.getSystemBuiltin()) && !existing.getCode().equals(role.getCode())) {
            throw new BizException("cannot change builtin role code");
        }
        existing.setName(role.getName());
        existing.setDescription(role.getDescription());
        existing.setEnabled(role.getEnabled() == null || role.getEnabled());
        roleMapper.updateById(existing);
        return existing;
    }

    public List<SysMenu> listAllMenus() {
        ensureCatalog();
        return menuMapper.selectList(new LambdaQueryWrapper<SysMenu>()
                .orderByAsc(SysMenu::getSortOrder)
                .orderByAsc(SysMenu::getId));
    }

    public PageResult<SysMenu> pageMenusFlat(PageQuery query) {
        ensureCatalog();
        return MapperPage.select(menuMapper, new LambdaQueryWrapper<SysMenu>()
                .orderByAsc(SysMenu::getSortOrder)
                .orderByAsc(SysMenu::getId), query);
    }

    @Transactional
    public SysMenu saveMenu(SysMenu menu) {
        ensureCatalog();
        if (!StringUtils.hasText(menu.getMenuCode()) || !StringUtils.hasText(menu.getTitle())) {
            throw new BizException("menu code and title required");
        }
        if (menu.getId() == null) {
            menu.setVisible(menu.getVisible() == null || menu.getVisible());
            if (menu.getMenuType() == null) {
                menu.setMenuType("ITEM");
            }
            if (menu.getSortOrder() == null) {
                menu.setSortOrder(0);
            }
            menuMapper.insert(menu);
            return menu;
        }
        SysMenu existing = menuMapper.selectById(menu.getId());
        if (existing == null) {
            throw new BizException("menu not found");
        }
        existing.setTitle(menu.getTitle());
        existing.setPath(menu.getPath());
        existing.setIcon(menu.getIcon());
        existing.setSortOrder(menu.getSortOrder() != null ? menu.getSortOrder() : existing.getSortOrder());
        existing.setVisible(menu.getVisible() != null ? menu.getVisible() : existing.getVisible());
        existing.setPermissionCode(menu.getPermissionCode());
        menuMapper.updateById(existing);
        return existing;
    }

    public List<Long> getRoleMenuIds(long roleId) {
        ensureCatalog();
        return roleMenuMapper.selectList(new LambdaQueryWrapper<SysRoleMenu>().eq(SysRoleMenu::getRoleId, roleId))
                .stream().map(SysRoleMenu::getMenuId).toList();
    }

    @Transactional
    public void setRoleMenus(long roleId, List<Long> menuIds) {
        ensureCatalog();
        roleMenuMapper.delete(new LambdaQueryWrapper<SysRoleMenu>().eq(SysRoleMenu::getRoleId, roleId));
        if (menuIds == null) {
            return;
        }
        for (Long menuId : new LinkedHashSet<>(menuIds)) {
            if (menuId == null) {
                continue;
            }
            SysRoleMenu rm = new SysRoleMenu();
            rm.setRoleId(roleId);
            rm.setMenuId(menuId);
            roleMenuMapper.insert(rm);
        }
    }

    public List<String> getRolePermissionCodes(long roleId) {
        ensureCatalog();
        return rolePermissionMapper.selectList(new LambdaQueryWrapper<SysRolePermission>()
                        .eq(SysRolePermission::getRoleId, roleId))
                .stream().map(SysRolePermission::getPermissionCode).sorted().toList();
    }

    @Transactional
    public void setRolePermissions(long roleId, List<String> permissionCodes) {
        ensureCatalog();
        rolePermissionMapper.delete(new LambdaQueryWrapper<SysRolePermission>().eq(SysRolePermission::getRoleId, roleId));
        if (permissionCodes == null) {
            return;
        }
        for (String code : new LinkedHashSet<>(permissionCodes)) {
            if (!StringUtils.hasText(code)) {
                continue;
            }
            SysRolePermission rp = new SysRolePermission();
            rp.setRoleId(roleId);
            rp.setPermissionCode(code.trim());
            rolePermissionMapper.insert(rp);
        }
    }

    public List<Map<String, Object>> listAssignments(Long userId, Long projectId) {
        ensureCatalog();
        LambdaQueryWrapper<SysUserRole> q = new LambdaQueryWrapper<SysUserRole>().eq(SysUserRole::getEnabled, true);
        if (userId != null) {
            q.eq(SysUserRole::getUserId, userId);
        }
        if (projectId != null) {
            q.and(w -> w.eq(SysUserRole::getProjectId, projectId).or().isNull(SysUserRole::getProjectId));
        }
        List<SysUserRole> rows = userRoleMapper.selectList(q);
        List<Map<String, Object>> out = new ArrayList<>();
        for (SysUserRole ur : rows) {
            SysRole role = roleMapper.selectById(ur.getRoleId());
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("id", ur.getId());
            m.put("userId", ur.getUserId());
            m.put("projectId", ur.getProjectId());
            m.put("roleId", ur.getRoleId());
            m.put("roleCode", role != null ? role.getCode() : null);
            m.put("roleName", role != null ? role.getName() : null);
            out.add(m);
        }
        return out;
    }

    public PageResult<Map<String, Object>> pageAssignments(Long userId, Long projectId, PageQuery query) {
        ensureCatalog();
        LambdaQueryWrapper<SysUserRole> q = new LambdaQueryWrapper<SysUserRole>().eq(SysUserRole::getEnabled, true);
        if (userId != null) {
            q.eq(SysUserRole::getUserId, userId);
        }
        if (projectId != null) {
            q.and(w -> w.eq(SysUserRole::getProjectId, projectId).or().isNull(SysUserRole::getProjectId));
        }
        PageResult<SysUserRole> page = MapperPage.select(userRoleMapper, q.orderByDesc(SysUserRole::getId), query);
        List<Map<String, Object>> out = new ArrayList<>();
        for (SysUserRole ur : page.getRecords()) {
            SysRole role = roleMapper.selectById(ur.getRoleId());
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("id", ur.getId());
            m.put("userId", ur.getUserId());
            m.put("projectId", ur.getProjectId());
            m.put("roleId", ur.getRoleId());
            m.put("roleCode", role != null ? role.getCode() : null);
            m.put("roleName", role != null ? role.getName() : null);
            out.add(m);
        }
        return PageResult.of(page.getTotal(), page.getPage(), page.getSize(), out);
    }

    @Transactional
    public SysUserRole assignUserRole(long userId, long roleId, Long projectId) {
        ensureCatalog();
        SysRole role = roleMapper.selectById(roleId);
        if (role == null || !Boolean.TRUE.equals(role.getEnabled())) {
            throw new BizException("role not found");
        }
        if ("PROJECT".equalsIgnoreCase(role.getRoleScope()) && projectId == null) {
            throw new BizException("project role requires projectId");
        }
        if ("PLATFORM".equalsIgnoreCase(role.getRoleScope())) {
            projectId = null;
        }
        SysUserRole existing = userRoleMapper.selectOne(new LambdaQueryWrapper<SysUserRole>()
                .eq(SysUserRole::getUserId, userId)
                .eq(SysUserRole::getRoleId, roleId)
                .eq(projectId != null, SysUserRole::getProjectId, projectId)
                .isNull(projectId == null, SysUserRole::getProjectId));
        if (existing != null) {
            existing.setEnabled(true);
            userRoleMapper.updateById(existing);
            syncProjectMemberIfNeeded(userId, projectId, role);
            return existing;
        }
        SysUserRole ur = new SysUserRole();
        ur.setUserId(userId);
        ur.setRoleId(roleId);
        ur.setProjectId(projectId);
        ur.setEnabled(true);
        userRoleMapper.insert(ur);
        syncProjectMemberIfNeeded(userId, projectId, role);
        return ur;
    }

    private void syncProjectMemberIfNeeded(long userId, Long projectId, SysRole role) {
        if (projectId == null || role == null || role.getCode() == null) {
            return;
        }
        if (!"PROJECT".equalsIgnoreCase(role.getRoleScope())) {
            return;
        }
        try {
            projectMemberService.addOrUpdateRoleCode(projectId, userId, role.getCode());
        } catch (RuntimeException ex) {
            // 自定义角色可能尚未同步到 project_member 角色表，忽略
        }
    }

    @Transactional
    public void removeAssignment(long assignmentId) {
        userRoleMapper.deleteById(assignmentId);
    }

    public Set<String> resolvePermissions(Long userId, long projectId, String projectMemberRoleCode, boolean platformAdmin) {
        if (platformAdmin) {
            return new HashSet<>(IamCatalogSeeder.allPermissionCodes());
        }
        Set<Long> roleIds = resolveRoleIds(userId, projectId, projectMemberRoleCode);
        Set<String> perms = new LinkedHashSet<>();
        for (Long roleId : roleIds) {
            perms.addAll(getRolePermissionCodes(roleId));
        }
        return perms;
    }

    public String resolvePrimaryRoleCode(Long userId, long projectId, String projectMemberRoleCode, boolean platformAdmin) {
        if (platformAdmin) {
            return ProjectRole.OWNER.name();
        }
        if (StringUtils.hasText(projectMemberRoleCode)) {
            return projectMemberRoleCode.trim().toUpperCase();
        }
        return ProjectRole.VIEWER.name();
    }

    public List<Map<String, Object>> menusForUser(Long userId, long projectId, String projectMemberRoleCode,
                                                   boolean platformAdmin) {
        ensureCatalog();
        if (platformAdmin) {
            return buildMenuTree(menuMapper.selectList(new LambdaQueryWrapper<SysMenu>()
                    .eq(SysMenu::getVisible, true)
                    .orderByAsc(SysMenu::getSortOrder)));
        }
        Set<Long> roleIds = resolveRoleIds(userId, projectId, projectMemberRoleCode);
        if (roleIds.isEmpty()) {
            return List.of();
        }
        Set<Long> allowedMenuIds = new HashSet<>();
        for (Long roleId : roleIds) {
            allowedMenuIds.addAll(getRoleMenuIds(roleId));
        }
        List<SysMenu> all = listAllMenus();
        Map<Long, SysMenu> byId = all.stream().collect(Collectors.toMap(SysMenu::getId, m -> m));
        Set<Long> withAncestors = new LinkedHashSet<>(allowedMenuIds);
        for (Long mid : allowedMenuIds) {
            Long pid = byId.get(mid) != null ? byId.get(mid).getParentId() : null;
            while (pid != null) {
                withAncestors.add(pid);
                pid = byId.get(pid) != null ? byId.get(pid).getParentId() : null;
            }
        }
        List<SysMenu> visible = all.stream()
                .filter(m -> Boolean.TRUE.equals(m.getVisible()))
                .filter(m -> withAncestors.contains(m.getId()))
                .toList();
        return buildMenuTree(visible);
    }

    private Set<Long> resolveRoleIds(Long userId, long projectId, String projectMemberRoleCode) {
        Set<Long> roleIds = new LinkedHashSet<>();
        if (StringUtils.hasText(projectMemberRoleCode)) {
            SysRole memberRole = roleMapper.selectOne(new LambdaQueryWrapper<SysRole>()
                    .eq(SysRole::getCode, projectMemberRoleCode.trim().toUpperCase()));
            if (memberRole != null) {
                roleIds.add(memberRole.getId());
            }
        }
        if (userId != null) {
            List<SysUserRole> extras = userRoleMapper.selectList(new LambdaQueryWrapper<SysUserRole>()
                    .eq(SysUserRole::getUserId, userId)
                    .eq(SysUserRole::getEnabled, true)
                    .and(w -> w.eq(SysUserRole::getProjectId, projectId).or().isNull(SysUserRole::getProjectId)));
            for (SysUserRole ur : extras) {
                roleIds.add(ur.getRoleId());
            }
        }
        return roleIds;
    }

    private List<Map<String, Object>> buildMenuTree(List<SysMenu> menus) {
        Map<Long, List<SysMenu>> byParent = menus.stream()
                .collect(Collectors.groupingBy(m -> m.getParentId() == null ? 0L : m.getParentId()));
        return buildChildren(byParent, 0L);
    }

    private List<Map<String, Object>> buildChildren(Map<Long, List<SysMenu>> byParent, Long parentKey) {
        List<SysMenu> level = byParent.getOrDefault(parentKey, List.of()).stream()
                .sorted(Comparator.comparing(SysMenu::getSortOrder).thenComparing(SysMenu::getId))
                .toList();
        List<Map<String, Object>> nodes = new ArrayList<>();
        for (SysMenu m : level) {
            Map<String, Object> node = new LinkedHashMap<>();
            String key = StringUtils.hasText(m.getPath()) ? m.getPath() : m.getMenuCode();
            node.put("key", key);
            node.put("menuCode", m.getMenuCode());
            node.put("title", m.getTitle());
            node.put("path", m.getPath());
            node.put("icon", m.getIcon());
            node.put("menuType", m.getMenuType());
            node.put("id", m.getId());
            List<Map<String, Object>> children = buildChildren(byParent, m.getId());
            if (!children.isEmpty()) {
                node.put("children", children);
            }
            nodes.add(node);
        }
        return nodes;
    }

    /** 项目成员 role_code 与 sys_role 对齐时的权限回退 */
    public Set<String> fallbackEnumPermissions(String roleCode) {
        try {
            return new HashSet<>(ProjectRolePermissions.permissionsFor(ProjectRole.from(roleCode)));
        } catch (Exception e) {
            return Set.of();
        }
    }
}