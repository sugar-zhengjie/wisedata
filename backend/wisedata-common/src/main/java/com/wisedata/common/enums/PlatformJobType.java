package com.wisedata.common.enums;

public enum PlatformJobType {
    ETL_FLOW,
    VOLUME_INGEST,
    EXTERNAL_SYNC,
    SEMANTIC_PUBLISH,
    /** 业务术语批量重新向量化 */
    TERM_REVECTORIZE
}