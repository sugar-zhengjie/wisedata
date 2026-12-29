package com.wisedata.analytics.graph;

import com.wisedata.core.analytics.dto.AnalyticsQuery;
import com.wisedata.core.analytics.dto.AskIntent;
import com.wisedata.core.analytics.dto.AskRunOptions;
import lombok.Builder;
import lombok.Data;

/**
 * Serializable session checkpoint for Ask Graph 澄清恢复（存于 Harness slot {@code askGraphCheckpoint}）.
 */
@Data
@Builder
public class AskGraphCheckpointRecord {

    private String baseQuestion;
    private String resumeFromNode;
    private AnalyticsQuery previous;
    private AskIntent intent;
    @Builder.Default
    private AskRunOptions options = AskRunOptions.none();
    private String graphThreadId;
    private String graphCheckpointId;
    private String interruptedBeforeNode;
}