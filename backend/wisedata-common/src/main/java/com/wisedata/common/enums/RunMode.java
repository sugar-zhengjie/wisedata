package com.wisedata.common.enums;

public enum RunMode {
    FULL,
    PREVIEW,
    /** 画布节点「重跑」：按预览行数执行至目标节点，并覆盖节点 ETL 数仓表 */
    NODE_RERUN
}
