package com.wisedata.harness.autonomy;

/**
 * 产品化自主性分级（非模型自治论文分级）。
 */
public enum AgentAutonomyLevel {
    /** 仅建议 / 澄清，不自动建仓 */
    L0_SUGGEST,
    /** 只读问数（默认） */
    L1_READ_ONLY_ASK,
    /** 问数后可自动 ETL materialize 草案 */
    L2_AUTO_ETL_DRAFT,
    /** 允许在策略通过时自动跑 ETL 作业（仍受治理/ triple-factor 约束） */
    L3_AUTO_ETL_RUN;

    /** 允许下发 {@code etl.materialize_draft} / Harness Agent 链建仓草案 */
    public boolean allowsEtlMaterialize() {
        return this == L2_AUTO_ETL_DRAFT || this == L3_AUTO_ETL_RUN;
    }

    /** 允许 Harness 链在 materialize+审批后继续 {@code etl.run_full}（仍受项目 auto-approve 等约束） */
    public boolean allowsEtlJobRun() {
        return this == L3_AUTO_ETL_RUN;
    }

    /** 允许只读问数与图表（含 L0 建议模式） */
    public boolean allowsAnalyticsAsk() {
        return true;
    }

    public static AgentAutonomyLevel from(Object raw) {
        if (raw == null) {
            return L1_READ_ONLY_ASK;
        }
        String s = raw.toString().trim().toUpperCase();
        if (s.isEmpty()) {
            return L1_READ_ONLY_ASK;
        }
        if ("L0".equals(s) || s.contains("SUGGEST")) {
            return L0_SUGGEST;
        }
        if ("L2".equals(s) || s.contains("DRAFT")) {
            return L2_AUTO_ETL_DRAFT;
        }
        if ("L3".equals(s) || s.contains("RUN")) {
            return L3_AUTO_ETL_RUN;
        }
        return L1_READ_ONLY_ASK;
    }
}