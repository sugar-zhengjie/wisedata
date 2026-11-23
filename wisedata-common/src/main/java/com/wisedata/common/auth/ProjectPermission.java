package com.wisedata.common.auth;

public final class ProjectPermission {

    public static final String GOVERNANCE_DECIDE = "governance:decide";
    public static final String ETL_WRITE = "etl:write";
    public static final String ETL_SUBMIT = "etl:submit";
    public static final String ETL_RUN_FULL = "etl:run_full";
    public static final String ETL_RUN_PREVIEW = "etl:run_preview";
    public static final String SEMANTIC_WRITE = "semantic:write";
    public static final String KNOWLEDGE_WRITE = "knowledge:write";
    public static final String WAREHOUSE_ALTER_SCHEMA = "warehouse:alter_schema";
    public static final String GRAPH_EDIT = "graph:edit";

    private ProjectPermission() {
    }
}