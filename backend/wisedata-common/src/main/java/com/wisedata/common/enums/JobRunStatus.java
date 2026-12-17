package com.wisedata.common.enums;

public enum JobRunStatus {
    PENDING,
    RUNNING,
    SUCCESS,
    FAILED,
    CANCELLED,
    SKIPPED,
    /** 预览增量复用：逻辑未变，直接沿用上次预览的数仓中间表 */
    REUSED
}
