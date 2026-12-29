package com.wisedata.core.analytics.graph;

/**
 * Node progress for SSE {@code graph_node} payloads and workflow trace alignment.
 */
public record AskGraphStreamEvent(
        String nodeId,
        String phase,
        boolean clarify,
        long durationMs,
        long completedAtEpochMs
) {
}