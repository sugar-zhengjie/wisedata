package com.wisedata.analytics.graph;

import com.alibaba.cloud.ai.graph.CompiledGraph;
import com.alibaba.cloud.ai.graph.NodeOutput;
import com.alibaba.cloud.ai.graph.OverAllState;
import com.alibaba.cloud.ai.graph.RunnableConfig;
import com.alibaba.cloud.ai.graph.action.InterruptionMetadata;
import com.alibaba.cloud.ai.graph.state.StateSnapshot;
import com.wisedata.core.analytics.dto.AnalyticsQuery;
import com.wisedata.core.analytics.dto.AskRunOptions;
import com.wisedata.core.analytics.graph.AskGraphCheckpointKeys;
import com.wisedata.core.analytics.graph.AskGraphStreamEvent;
import com.wisedata.core.analytics.graph.AskWorkflowGraphState;
import com.wisedata.core.config.AnalyticsProperties;
import com.wisedata.harness.facade.AgentRequest;
import com.wisedata.harness.facade.AgentResponse;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import reactor.core.publisher.Flux;

import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.function.Consumer;

@Slf4j
@Service
@RequiredArgsConstructor
public class AskWorkflowGraphOrchestrator {

    private final CompiledGraph askWorkflowCompiledGraph;
    private final AnalyticsProperties analyticsProperties;
    private final AskWorkflowGraphShadowRunner shadowRunner;
    private final AskGraphCheckpointService checkpointService;
    private final AskWorkflowFacadeGraphNodes facadeGraphNodes;

    public AgentResponse invoke(AgentRequest request, AnalyticsQuery previous, AskRunOptions options,
                                Consumer<AskGraphStreamEvent> progress) {
        AgentRequest effective = withResumeConstraint(request);
        AskWorkflowGraphState initial = AskWorkflowGraphState.builder()
                .question(effective.getUserMessage())
                .previous(previous)
                .options(options == null ? AskRunOptions.none() : options)
                .askStartNano(System.nanoTime())
                .build();
        if (checkpointService.shouldResume(effective)) {
            initial = checkpointService.applyResume(effective, initial);
        }
        Map<String, Object> inputs = AskWorkflowGraphFactory.initialState(effective, initial);
        boolean resume = checkpointService.shouldResume(effective);
        RunnableConfig config = checkpointService.buildRunnableConfig(effective, resume);
        Optional<OverAllState> terminal = invokeGraph(effective, inputs, config, resume, progress);
        Optional<InterruptionMetadata> interrupted = askWorkflowCompiledGraph.getPendingInterruption(config);
        if (interrupted.isPresent() && analyticsProperties.isAskGraphClarifyCheckpointEnabled()) {
            terminal = finishInterruptedGraph(config, interrupted.get());
        }
        AskWorkflowHarnessContext harness = terminal
                .flatMap(s -> s.value("harness", AskWorkflowHarnessContext.class))
                .orElseGet(() -> (AskWorkflowHarnessContext) inputs.get("harness"));
        AskWorkflowGraphState workflow = terminal
                .flatMap(s -> s.value("workflow", AskWorkflowGraphState.class))
                .orElse(initial);
        if (analyticsProperties.isAskWorkflowGraphShadow()) {
            shadowRunner.compareAsync(effective.getUserMessage(), previous, options, workflow.getExecution());
        }
        AgentResponse response = harness.getAgentResponse();
        if (response == null) {
            throw new IllegalStateException(
                    "ask workflow graph ended without AgentResponse, route="
                            + workflow.getRoute()
                            + ", success="
                            + (workflow.getExecution() != null && workflow.getExecution().isSuccess()));
        }
        if (isClarifyResponse(response) && analyticsProperties.isAskGraphClarifyCheckpointEnabled()) {
            StateSnapshot snap = askWorkflowCompiledGraph.getState(config);
            RunnableConfig snapConfig = snap != null ? snap.config() : config;
            String interruptNode = interrupted.map(InterruptionMetadata::node).orElse("map_terminal");
            checkpointService.saveAfterClarify(
                    effective.getSessionId(), workflow, snapConfig, interruptNode);
        } else if (!isClarifyResponse(response)) {
            checkpointService.clear(effective.getSessionId());
        }
        return response;
    }

    private Optional<OverAllState> finishInterruptedGraph(RunnableConfig config, InterruptionMetadata meta) {
        StateSnapshot snap = askWorkflowCompiledGraph.getState(config);
        if (snap == null || snap.state() == null) {
            return Optional.empty();
        }
        OverAllState state = snap.state();
        AskWorkflowGraphState wf = AskWorkflowGraphFactory.workflow(state);
        AskWorkflowHarnessContext harness = AskWorkflowGraphFactory.harness(state);
        facadeGraphNodes.mapTerminal(wf, harness);
        log.info("ask graph interrupt before={} threadId={}", meta.node(), config.threadId().orElse(""));
        return Optional.of(state);
    }

    private static boolean isClarifyResponse(AgentResponse response) {
        if (response.getEvents() == null) {
            return false;
        }
        return response.getEvents().stream()
                .anyMatch(e -> "clarification_required".equals(e.getType()));
    }

    private AgentRequest withResumeConstraint(AgentRequest request) {
        if (!checkpointService.shouldResume(request)) {
            return request;
        }
        Map<String, Object> constraints = new HashMap<>(
                request.getConstraints() == null ? Map.of() : request.getConstraints());
        constraints.put(AskGraphCheckpointKeys.CONSTRAINT_RESUME_ASK_GRAPH, true);
        return request.toBuilder().constraints(constraints).build();
    }

    private Optional<OverAllState> invokeGraph(AgentRequest effective, Map<String, Object> inputs,
                                                RunnableConfig config, boolean resume,
                                                Consumer<AskGraphStreamEvent> progress) {
        if (checkpointService.hasSaverCheckpointResume(effective, resume)) {
            try {
                Map<String, Object> resumeInputs = Map.of();
                Optional<OverAllState> fromSaver = progress == null
                        ? askWorkflowCompiledGraph.invoke(resumeInputs, config)
                        : invokeStreaming(resumeInputs, config, progress);
                if (fromSaver.isPresent()) {
                    log.info("ask graph resumed from saver threadId={}", config.threadId().orElse(""));
                    return fromSaver;
                }
            } catch (Exception ex) {
                log.warn("ask graph saver resume failed session={}, fallback slot seed: {}",
                        effective.getSessionId(), ex.getMessage());
                RunnableConfig fallback = RunnableConfig.builder()
                        .threadId(config.threadId().orElse(checkpointService.resolveGraphThreadId(effective, true)))
                        .build();
                return progress == null
                        ? askWorkflowCompiledGraph.invoke(inputs, fallback)
                        : invokeStreaming(inputs, fallback, progress);
            }
        }
        return progress == null
                ? askWorkflowCompiledGraph.invoke(inputs, config)
                : invokeStreaming(inputs, config, progress);
    }

    private Optional<OverAllState> invokeStreaming(Map<String, Object> inputs, RunnableConfig config,
                                                   Consumer<AskGraphStreamEvent> progress) {
        final OverAllState[] latest = {null};
        Flux<NodeOutput> flux = askWorkflowCompiledGraph.stream(inputs, config);
        flux.doOnNext(output -> {
            if (output.isSTART() || output.isEND()) {
                return;
            }
            if (output instanceof InterruptionMetadata meta) {
                log.debug("ask graph stream interrupt node={}", meta.node());
            }
            latest[0] = output.state();
            AskWorkflowGraphState wf = AskWorkflowGraphFactory.workflow(output.state());
            if (wf.getStreamEvents() != null && !wf.getStreamEvents().isEmpty()) {
                AskGraphStreamEvent event = wf.getStreamEvents().get(wf.getStreamEvents().size() - 1);
                progress.accept(event);
            }
        }).blockLast();
        return Optional.ofNullable(latest[0]);
    }
}