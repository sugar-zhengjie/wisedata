package com.wisedata.core.analytics.graph;

import com.wisedata.core.analytics.dto.AnalyticsExecution;
import com.wisedata.core.analytics.dto.AnalyticsQuery;
import com.wisedata.core.analytics.dto.AskCompileContext;
import com.wisedata.core.analytics.dto.AskEvidencePack;
import com.wisedata.core.analytics.dto.AskIntent;
import com.wisedata.core.analytics.dto.AskPlanAttempt;
import com.wisedata.core.analytics.dto.AskRunOptions;
import lombok.Builder;
import lombok.Data;

import java.util.ArrayList;
import java.util.List;

/**
 * Mutable workflow carrier stored in Alibaba Graph {@code OverAllState} under key {@code workflow}.
 */
@Data
@Builder
public class AskWorkflowGraphState {

    private String question;
    private AnalyticsQuery previous;
    @Builder.Default
    private AskRunOptions options = AskRunOptions.none();

    private AskIntent intent;
    private String workQuestion;
    private AskEvidencePack evidencePack;
    private AnalyticsQuery plannedQuery;
    private String validationFeedback;
    private AskPlanAttempt.Status lastPlanStatus;
    private String planDetail;
    private String lastValidationError;
    private boolean legacyEnabled;
    private boolean legacyHit;

    private AnalyticsExecution execution;
    /** Routing keys: continue | clarify | verified | legacy_plan | v2 | done | non_analytics */
    @Builder.Default
    private String route = "continue";

    @Builder.Default
    private List<AskGraphStreamEvent> streamEvents = new ArrayList<>();

    /** Nanotime at graph entry for flywheel duration. */
    private long askStartNano;

    /** 澄清恢复：跳过 boundary/intent，从 {@link #resumeFromNode} 进入子图 */
    private boolean graphResume;
    /** plan | evidence | intent */
    private String resumeFromNode;
    /** 澄清前的原始问句（与 {@link #question} 补充句合并） */
    private String baseQuestion;

    /** execute 失败后回 plan 的次数 */
    private int executeRetryCount;
    /** 最近一次 SQL 执行错误（供 plan 修正） */
    private String lastExecuteError;
    /** 本轮回规划内的 Reflexion 要点（有界列表） */
    @Builder.Default
    private List<String> planReflectionNotes = new ArrayList<>();

    public void pushNode(String nodeId, String phase, boolean clarify, long durationMs) {
        if (streamEvents == null) {
            streamEvents = new ArrayList<>();
        }
        streamEvents.add(new AskGraphStreamEvent(nodeId, phase, clarify, durationMs, System.currentTimeMillis()));
    }

    public AskCompileContext toCompileContext() {
        return AskCompileContext.builder()
                .question(question)
                .previous(previous)
                .options(options)
                .build();
    }
}