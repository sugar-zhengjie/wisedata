package com.wisedata.common.enums;

public enum PlatformJobType {
    ETL_FLOW,
    VOLUME_INGEST,
    EXTERNAL_SYNC,
    SEMANTIC_PUBLISH,
    /** 业务术语批量重新向量化 */
    TERM_REVECTORIZE,
    /** 报表或看板按 cron 重跑查询 */
    BI_REFRESH,
    /** 治理通过后 DSL Golden 回归 */
    HARNESS_GOLDEN_EVAL,
    SEMANTIC_VERIFY
}