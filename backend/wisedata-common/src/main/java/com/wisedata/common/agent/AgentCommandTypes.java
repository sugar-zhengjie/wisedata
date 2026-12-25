package com.wisedata.common.agent;

/**
 * Harness Agent 间结构化命令类型（领域 Agent 只产出命令，由 Harness 编排执行）。
 */
public final class AgentCommandTypes {

    public static final String ETL_MATERIALIZE_DRAFT = "etl.materialize_draft";
    public static final String ETL_SUBMIT_APPROVAL = "etl.submit_approval";
    public static final String ETL_RUN_FULL = "etl.run_full";

    public static final String CATALOG_INGEST_VOLUME = "catalog.ingest_volume";
    public static final String GOVERNANCE_VALIDATE = "governance.validate";
    public static final String GOVERNANCE_SUBMIT_METRIC_PUBLISH = "governance.submit_metric_publish";

    private AgentCommandTypes() {
    }
}