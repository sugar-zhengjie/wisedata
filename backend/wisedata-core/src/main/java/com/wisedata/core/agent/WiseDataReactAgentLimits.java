package com.wisedata.core.agent;

import com.alibaba.cloud.ai.graph.CompileConfig;
import com.alibaba.cloud.ai.graph.agent.Builder;
import com.alibaba.cloud.ai.graph.agent.hook.modelcalllimit.ModelCallLimitHook;
import com.alibaba.cloud.ai.graph.agent.hook.toolcalllimit.ToolCallLimitHook;
import com.alibaba.cloud.ai.graph.checkpoint.savers.MemorySaver;

/**
 * WiseData 统一的 ReAct 有界执行：模型轮次、工具总次数、单工具重复上限与图递归深度。
 */
public final class WiseDataReactAgentLimits {

    public static final int DEFAULT_MAX_STEPS = 8;
    private static final int MIN_RECURSION = 25;

    private WiseDataReactAgentLimits() {
    }

    /**
     * @param maxSteps 最大模型/工具步数；&lt;=0 时使用 {@link #DEFAULT_MAX_STEPS}
     * @param memoryCheckpoint 是否在 Agent 上挂 MemorySaver（多轮同 threadId）
     */
    public static void apply(Builder builder, int maxSteps, boolean memoryCheckpoint) {
        int steps = maxSteps > 0 ? maxSteps : DEFAULT_MAX_STEPS;
        int recursion = Math.max(steps * 3, MIN_RECURSION);
        int maxCallsPerTool = 2;
        builder.compileConfig(CompileConfig.builder().recursionLimit(recursion).build())
                .toolCallLimits(maxCallsPerTool, steps)
                .hooks(
                        ModelCallLimitHook.builder()
                                .runLimit(steps)
                                .exitBehavior(ModelCallLimitHook.ExitBehavior.ERROR)
                                .build(),
                        ToolCallLimitHook.builder()
                                .runLimit(steps)
                                .exitBehavior(ToolCallLimitHook.ExitBehavior.ERROR)
                                .build());
        if (memoryCheckpoint) {
            builder.saver(new MemorySaver());
        }
    }

    public static String userFacingLimitMessage(String agentLabel, Throwable cause) {
        String raw = cause == null ? "" : cause.getMessage();
        if (raw == null) {
            raw = "";
        }
        String lower = raw.toLowerCase();
        if (lower.contains("limit") || lower.contains("exceeded") || lower.contains("recursion")) {
            return agentLabel + " 已达步数或工具调用上限，请缩小任务范围或分步执行。详情：" + raw;
        }
        return agentLabel + " 执行失败：" + raw;
    }
}