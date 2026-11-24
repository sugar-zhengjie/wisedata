package com.wisedata.common.auth;

import java.util.EnumMap;
import java.util.Map;
import java.util.Set;

public final class ProjectRolePermissions {

    private static final Map<ProjectRole, Set<String>> MAP = new EnumMap<>(ProjectRole.class);

    static {
        MAP.put(ProjectRole.OWNER, Set.of(
                ProjectPermission.GOVERNANCE_DECIDE,
                ProjectPermission.ETL_WRITE,
                ProjectPermission.ETL_SUBMIT,
                ProjectPermission.ETL_RUN_FULL,
                ProjectPermission.ETL_RUN_PREVIEW,
                ProjectPermission.SEMANTIC_WRITE,
                ProjectPermission.KNOWLEDGE_WRITE,
                ProjectPermission.WAREHOUSE_ALTER_SCHEMA,
                ProjectPermission.GRAPH_EDIT));
        MAP.put(ProjectRole.DEVELOPER, Set.of(
                ProjectPermission.ETL_WRITE,
                ProjectPermission.ETL_SUBMIT,
                ProjectPermission.ETL_RUN_FULL,
                ProjectPermission.ETL_RUN_PREVIEW,
                ProjectPermission.SEMANTIC_WRITE,
                ProjectPermission.KNOWLEDGE_WRITE,
                ProjectPermission.WAREHOUSE_ALTER_SCHEMA,
                ProjectPermission.GRAPH_EDIT));
        MAP.put(ProjectRole.APPROVER, Set.of(
                ProjectPermission.GOVERNANCE_DECIDE,
                ProjectPermission.ETL_SUBMIT,
                ProjectPermission.ETL_RUN_PREVIEW));
        MAP.put(ProjectRole.ANALYST, Set.of(ProjectPermission.ETL_RUN_PREVIEW));
        MAP.put(ProjectRole.VIEWER, Set.of());
    }

    private ProjectRolePermissions() {
    }

    public static Set<String> permissionsFor(ProjectRole role) {
        return MAP.getOrDefault(role, Set.of());
    }
}