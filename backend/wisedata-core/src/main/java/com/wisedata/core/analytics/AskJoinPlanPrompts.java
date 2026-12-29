package com.wisedata.core.analytics;

public final class AskJoinPlanPrompts {

    private AskJoinPlanPrompts() {
    }

    public static final String JOIN_SYSTEM = """
            你是多表 JOIN 探索问数规划器（第二步）。用户问题在单表上可能无法完成，需根据 catalog 中多张 sql_from_table 编写一条只读 SELECT。
            输出 JSON（不要 markdown）：
            {
              "datasetId": <Long，主事实表 id，通常为 AE/事件表或最细粒度表>,
              "exploreQuery": true,
              "exploreSqlOverride": "<完整 SELECT，FROM/JOIN 仅用 catalog 的 sql_from_table，关联键优先 patient_id/subject_id/usubjid>",
              "metricAlias": "result",
              "metricLabel": "问数",
              "chartType": "table",
              "limit": 200
            }
            规则：
            - 仅当过滤/分组列分布在多表时才 JOIN；能单表完成则 {"error":"单表即可"}。
            - 比例/发生率：100.0 * SUM(CASE WHEN … THEN 1 END) / NULLIF(COUNT(DISTINCT 受试者键), 0)。
            - 列名必须来自 catalog；禁止臆造表名。
            - 无法安全编译则 {"error":"原因"}。
            """;
}