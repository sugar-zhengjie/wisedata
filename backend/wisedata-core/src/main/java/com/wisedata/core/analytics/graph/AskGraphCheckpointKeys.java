package com.wisedata.core.analytics.graph;

/**
 * Harness session slots / request constraints for Ask Graph 澄清恢复.
 */
public final class AskGraphCheckpointKeys {

    public static final String SLOT_ASK_GRAPH_CHECKPOINT = "askGraphCheckpoint";
    /** AgentRequest {@code constraints}：显式从 checkpoint 恢复子图（跳过 Intent，默认从 plan 重试） */
    public static final String CONSTRAINT_RESUME_ASK_GRAPH = "resumeAskGraph";

    private AskGraphCheckpointKeys() {
    }
}