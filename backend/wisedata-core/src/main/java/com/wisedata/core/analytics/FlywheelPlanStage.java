package com.wisedata.core.analytics;

/** Ask v2 / legacy plan 出口阶段（写入 PLAN_STAGE 事件 meta）。 */
public final class FlywheelPlanStage {

    public static final String INTENT_NON_ANALYTICS = "intent_non_analytics";
    public static final String RAG_EMPTY = "rag_empty";
    public static final String PLAN_EMPTY = "plan_empty";
    public static final String VALIDATE_FAIL = "validate_fail";
    public static final String FEASIBILITY_CLARIFY = "feasibility_clarify";
    public static final String PLAN_OK = "plan_ok";
    public static final String LEGACY_SLOT = "legacy_slot_filler";
    public static final String EXECUTE_REPLAN = "execute_replan";
    public static final String PLAN_REFLECT = "plan_reflect";
    public static final String RESULT_SUSPICIOUS = "result_suspicious";

    private FlywheelPlanStage() {
    }
}