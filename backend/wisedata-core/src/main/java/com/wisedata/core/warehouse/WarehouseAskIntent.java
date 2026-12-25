package com.wisedata.core.warehouse;

/**
 * 问数/建仓意图：清洗入明细 vs 明细层分析 vs 汇总/应用层统计。
 */
public enum WarehouseAskIntent {
    /** ODS→DWD 等清洗、过滤、标准化，不做汇总指标问答 */
    CLEANING_TO_DWD,
    /** 明细层上的计数/占比/分层（默认 DWD） */
    ANALYTICS_DETAIL,
    /** 汇总、Top、趋势等（目标 DWS/ADS） */
    ANALYTICS_AGGREGATE
}