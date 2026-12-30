package com.wisedata.analytics.graph;

import com.alibaba.cloud.ai.graph.checkpoint.BaseCheckpointSaver;

/**
 * 可选 Redis checkpoint（由 {@link AskWorkflowRedisCheckpointConfiguration} 注册）。
 */
public record AskWorkflowRedisCheckpointSaverHolder(BaseCheckpointSaver saver) {
}