package com.wisedata.core.auth;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.wisedata.common.auth.ProjectPermission;
import com.wisedata.common.auth.ProjectRole;
import com.wisedata.common.auth.ProjectRolePermissions;
import com.wisedata.core.entity.SysMenu;
import com.wisedata.core.entity.SysRole;
import com.wisedata.core.entity.SysRoleMenu;
import com.wisedata.core.entity.SysRolePermission;
import com.wisedata.core.mapper.SysMenuMapper;
import com.wisedata.core.mapper.SysRoleMapper;
import com.wisedata.core.mapper.SysRoleMenuMapper;
import com.wisedata.core.mapper.SysRolePermissionMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

@Component
@RequiredArgsConstructor
public class IamCatalogSeeder {

    private final SysMenuMapper menuMapper;
    private final SysRoleMapper roleMapper;
    private final SysRoleMenuMapper roleMenuMapper;
    private final SysRolePermissionMapper rolePermissionMapper;

    public void seedIfEmpty() {
        if (menuMapper.selectCount(null) > 0) {
            return;
        }
        Map<String, Long> menuIds = new LinkedHashMap<>();
        record MenuRow(String parentCode, String code, String title, String path, String icon, String type, int sort) {}
        List<MenuRow> rows = List.of(
                new MenuRow(null, "grp_home", "首页与问数", null, null, "GROUP", 10),
                new MenuRow("grp_home", "home", "首页", "/", "HomeOutlined", "ITEM", 11),
                new MenuRow("grp_home", "workbench", "问数 Workflow", "/workbench", "MessageOutlined", "ITEM", 12),
                new MenuRow("grp_home", "bi_charts", "BI 报表", "/bi/charts", "PieChartOutlined", "ITEM", 13),
                new MenuRow("grp_home", "bi_dashboards", "BI 看板", "/bi/dashboards", "PieChartOutlined", "ITEM", 14),

                new MenuRow(null, "grp_dw", "数仓开发", null, null, "GROUP", 20),
                new MenuRow("grp_dw", "datasources", "数据源", "/datasources", "DatabaseOutlined", "ITEM", 21),
                new MenuRow("grp_dw", "datasets", "数据集", "/datasets", "TableOutlined", "ITEM", 22),
                new MenuRow("grp_dw", "wh_planning", "数仓规划", "/warehouse/planning", "TableOutlined", "ITEM", 23),
                new MenuRow("grp_dw", "wh_ods_dwd", "AI 清洗到 DWD", "/warehouse/ods-to-dwd", "TableOutlined", "ITEM", 24),
                new MenuRow("grp_dw", "etl_flows", "数据清洗 ETL", "/etl/flows", "NodeIndexOutlined", "ITEM", 25),
                new MenuRow("grp_dw", "etl_jobs", "ETL 作业", "/etl/jobs", "DeploymentUnitOutlined", "ITEM", 26),

                new MenuRow(null, "grp_semantic", "指标与语义", null, null, "GROUP", 30),
                new MenuRow("grp_semantic", "semantic_sub", "语义建模", null, "BarChartOutlined", "GROUP", 31),
                new MenuRow("semantic_sub", "sem_discover", "语义发现", "/semantic/discover", null, "ITEM", 32),
                new MenuRow("semantic_sub", "sem_metrics", "指标维护", "/semantic/metrics", null, "ITEM", 33),
                new MenuRow("semantic_sub", "sem_dimensions", "维度维护", "/semantic/dimensions", null, "ITEM", 34),
                new MenuRow("semantic_sub", "sem_entities", "实体维护", "/semantic/entities", null, "ITEM", 35),
                new MenuRow("semantic_sub", "sem_bindings", "物理绑定", "/semantic/bindings", null, "ITEM", 36),
                new MenuRow("grp_semantic", "unity_semantics", "Unity 语义", "/unity/semantics", "ReadOutlined", "ITEM", 37),

                new MenuRow(null, "grp_knowledge", "知识库", null, null, "GROUP", 40),
                new MenuRow("grp_knowledge", "standards", "数据标准", "/standards", "ReadOutlined", "ITEM", 41),
                new MenuRow("grp_knowledge", "terms", "业务术语", "/knowledge/terms", "ReadOutlined", "ITEM", 42),
                new MenuRow("grp_knowledge", "docs", "知识文档", "/knowledge/docs", "FileTextOutlined", "ITEM", 43),

                new MenuRow(null, "grp_catalog", "数据资产", null, null, "GROUP", 50),
                new MenuRow("grp_catalog", "tc_catalog", "资产目录总览", "/catalog/tccatalog", "FolderOpenOutlined", "ITEM", 51),
                new MenuRow("grp_catalog", "volumes", "文件卷管理", "/catalog/volumes", "FolderOpenOutlined", "ITEM", 52),

                new MenuRow(null, "grp_gov", "治理与质量", null, null, "GROUP", 60),
                new MenuRow("grp_gov", "data_map", "数据地图", "/catalog/map", "ApartmentOutlined", "ITEM", 61),
                new MenuRow("grp_gov", "lineage", "数据血缘", "/project/graphs", "ShareAltOutlined", "ITEM", 62),
                new MenuRow("grp_gov", "quality", "数据质量", "/quality/rules", "TableOutlined", "ITEM", 63),
                new MenuRow("grp_gov", "approvals", "治理审批", "/governance/approvals", "AuditOutlined", "ITEM", 64),

                new MenuRow(null, "grp_ops", "AI 与运维", null, null, "GROUP", 70),
                new MenuRow("grp_ops", "models", "模型配置", "/models", "RobotOutlined", "ITEM", 71),
                new MenuRow("grp_ops", "guardrails", "Agent 安全", "/security/guardrails", "SafetyCertificateOutlined", "ITEM", 72),
                new MenuRow("grp_ops", "platform_jobs", "平台作业", "/platform/jobs", "CloudSyncOutlined", "ITEM", 73),
                new MenuRow("grp_ops", "harness_eval", "Harness 评测", "/harness/eval", "AuditOutlined", "ITEM", 74),

                new MenuRow(null, "grp_admin", "平台管理", null, null, "GROUP", 80),
                new MenuRow("grp_admin", "admin_users", "用户管理", "/admin/users", "TeamOutlined", "ITEM", 81),
                new MenuRow("grp_admin", "admin_projects", "项目管理", "/admin/projects", "ProjectOutlined", "ITEM", 82),
                new MenuRow("grp_admin", "admin_members", "项目成员", "/admin/project-members", "TeamOutlined", "ITEM", 83),
                new MenuRow("grp_admin", "admin_roles", "角色管理", "/admin/roles", "SafetyCertificateOutlined", "ITEM", 84),
                new MenuRow("grp_admin", "admin_menus", "菜单管理", "/admin/menus", "ApartmentOutlined", "ITEM", 85),
                new MenuRow("grp_admin", "admin_assignments", "人员授权", "/admin/assignments", "TeamOutlined", "ITEM", 86)
        );
        for (MenuRow row : rows) {
            Long parentId = row.parentCode() == null ? null : menuIds.get(row.parentCode());
            SysMenu m = new SysMenu();
            m.setParentId(parentId);
            m.setMenuCode(row.code());
            m.setTitle(row.title());
            m.setPath(row.path());
            m.setIcon(row.icon());
            m.setMenuType(row.type());
            m.setSortOrder(row.sort());
            m.setVisible(true);
            menuMapper.insert(m);
            menuIds.put(row.code(), m.getId());
        }

        Map<String, Long> roleIds = new LinkedHashMap<>();
        seedRole(roleIds, "OWNER", "项目所有者", "PROJECT", ProjectRolePermissions.permissionsFor(ProjectRole.OWNER));
        seedRole(roleIds, "DEVELOPER", "开发者", "PROJECT", ProjectRolePermissions.permissionsFor(ProjectRole.DEVELOPER));
        seedRole(roleIds, "APPROVER", "审批者", "PROJECT", ProjectRolePermissions.permissionsFor(ProjectRole.APPROVER));
        seedRole(roleIds, "ANALYST", "分析师", "PROJECT", ProjectRolePermissions.permissionsFor(ProjectRole.ANALYST));
        seedRole(roleIds, "VIEWER", "只读", "PROJECT", ProjectRolePermissions.permissionsFor(ProjectRole.VIEWER));
        seedRole(roleIds, "PLATFORM_ADMIN", "平台管理员", "PLATFORM", Set.of());

        List<String> allMenus = new ArrayList<>(menuIds.keySet());
        List<String> viewerMenus = List.of(
                "grp_home", "home", "workbench", "bi_charts", "bi_dashboards",
                "grp_catalog", "tc_catalog", "volumes",
                "grp_gov", "data_map", "lineage", "quality");
        List<String> analystMenus = concat(viewerMenus, List.of(
                "grp_dw", "etl_jobs", "grp_semantic", "semantic_sub", "sem_discover", "sem_metrics",
                "unity_semantics", "grp_knowledge", "terms"));
        List<String> approverMenus = concat(analystMenus, List.of("grp_gov", "approvals"));
        List<String> devMenus = allMenus.stream().filter(c -> !c.startsWith("admin_") && !"grp_admin".equals(c)).toList();
        List<String> ownerMenus = devMenus;
        List<String> adminMenus = allMenus;

        linkMenus(roleIds.get("VIEWER"), viewerMenus, menuIds);
        linkMenus(roleIds.get("ANALYST"), analystMenus, menuIds);
        linkMenus(roleIds.get("APPROVER"), approverMenus, menuIds);
        linkMenus(roleIds.get("DEVELOPER"), devMenus, menuIds);
        linkMenus(roleIds.get("OWNER"), ownerMenus, menuIds);
        linkMenus(roleIds.get("PLATFORM_ADMIN"), adminMenus, menuIds);
    }

    private void seedRole(Map<String, Long> roleIds, String code, String name, String scope, Set<String> perms) {
        SysRole role = new SysRole();
        role.setCode(code);
        role.setName(name);
        role.setRoleScope(scope);
        role.setSystemBuiltin(true);
        role.setEnabled(true);
        roleMapper.insert(role);
        roleIds.put(code, role.getId());
        for (String p : perms) {
            SysRolePermission rp = new SysRolePermission();
            rp.setRoleId(role.getId());
            rp.setPermissionCode(p);
            rolePermissionMapper.insert(rp);
        }
    }

    private static List<String> concat(List<String> a, List<String> b) {
        List<String> out = new ArrayList<>(a);
        out.addAll(b);
        return out.stream().distinct().collect(Collectors.toList());
    }

    private void linkMenus(Long roleId, List<String> menuCodes, Map<String, Long> menuIds) {
        for (String code : menuCodes) {
            Long mid = menuIds.get(code);
            if (mid == null || roleId == null) {
                continue;
            }
            SysRoleMenu rm = new SysRoleMenu();
            rm.setRoleId(roleId);
            rm.setMenuId(mid);
            roleMenuMapper.insert(rm);
        }
    }

    /** 所有可配置的 API 权限码 */
    public static List<String> allPermissionCodes() {
        return List.of(
                ProjectPermission.GOVERNANCE_DECIDE,
                ProjectPermission.ETL_WRITE,
                ProjectPermission.ETL_SUBMIT,
                ProjectPermission.ETL_RUN_FULL,
                ProjectPermission.ETL_RUN_PREVIEW,
                ProjectPermission.SEMANTIC_WRITE,
                ProjectPermission.KNOWLEDGE_WRITE,
                ProjectPermission.WAREHOUSE_ALTER_SCHEMA,
                ProjectPermission.GRAPH_EDIT);
    }
}