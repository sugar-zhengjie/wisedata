package com.wisedata.analytics.graph;

import com.alibaba.cloud.ai.graph.CompileConfig;
import com.alibaba.cloud.ai.graph.CompiledGraph;
import com.alibaba.cloud.ai.graph.OverAllState;
import com.alibaba.cloud.ai.graph.StateGraph;
import com.alibaba.cloud.ai.graph.exception.GraphStateException;
import com.alibaba.cloud.ai.graph.state.strategy.ReplaceStrategy;
import com.wisedata.core.analytics.graph.AskWorkflowCoreNodes;
import com.wisedata.core.analytics.graph.AskWorkflowGraphState;
import com.wisedata.harness.facade.AgentRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.util.Map;
import java.util.Optional;

import static com.alibaba.cloud.ai.graph.StateGraph.END;
import static com.alibaba.cloud.ai.graph.StateGraph.START;
import static com.alibaba.cloud.ai.graph.action.AsyncEdgeAction.edge_async;
import static com.alibaba.cloud.ai.graph.action.AsyncNodeAction.node_async;

@Configuration
@RequiredArgsConstructor
public class AskWorkflowGraphFactory {

    private final AskWorkflowCoreNodes coreNodes;
    private final AskWorkflowFacadeGraphNodes facadeNodes;

    @Bean
    public CompiledGraph askWorkflowCompiledGraph(CompileConfig askWorkflowGraphCompileConfig) throws GraphStateException {
        return new StateGraph(() -> Map.of(
                        "workflow", new ReplaceStrategy(),
                        "harness", new ReplaceStrategy()))
                .addNode("resume_gate", node_async(this::resumeGate))
                .addNode("boundary", node_async(this::boundary))
                .addNode("legacy_plan", node_async(this::legacyPlan))
                .addNode("intent", node_async(this::intent))
                .addNode("evidence", node_async(this::evidence))
                .addNode("reflect", node_async(this::reflect))
                .addNode("plan", node_async(this::plan))
                .addNode("join", node_async(this::join))
                .addNode("legacy", node_async(this::legacy))
                .addNode("clarify_diagnostic", node_async(this::clarifyDiagnostic))
                .addNode("feasibility", node_async(this::feasibility))
                .addNode("execute", node_async(this::execute))
                .addNode("catalog", node_async(this::catalog))
                .addNode("map_terminal", node_async(this::mapTerminal))
                .addNode("map_slots", node_async(this::mapSlots))
                .addNode("events", node_async(this::events))
                .addNode("report", node_async(this::report))
                .addNode("narrative", node_async(this::narrative))
                .addNode("warehouse", node_async(this::warehouse))
                .addNode("finalize", node_async(this::finalizeNode))
                .addEdge(START, "resume_gate")
                .addConditionalEdges("resume_gate", edge_async(s -> route(s, "resume_gate")),
                        Map.of("boundary", "boundary", "plan", "plan", "evidence", "evidence", "intent", "intent"))
                .addConditionalEdges("boundary", edge_async(s -> route(s, "boundary")),
                        Map.of("legacy_plan", "legacy_plan", "intent", "intent", "map_terminal", "map_terminal"))
                .addConditionalEdges("legacy_plan", edge_async(s -> route(s, "legacy_plan")),
                        Map.of("execute", "execute", "map_terminal", "map_terminal"))
                .addConditionalEdges("intent", edge_async(s -> route(s, "intent")),
                        Map.of("evidence", "evidence", "map_terminal", "map_terminal"))
                .addConditionalEdges("evidence", edge_async(s -> route(s, "evidence")),
                        Map.of("plan", "plan", "clarify_diagnostic", "clarify_diagnostic"))
                .addConditionalEdges("plan", edge_async(s -> route(s, "plan")),
                        Map.of("feasibility", "feasibility", "join", "join"))
                .addConditionalEdges("join", edge_async(s -> route(s, "join")),
                        Map.of("feasibility", "feasibility", "legacy", "legacy"))
                .addConditionalEdges("legacy", edge_async(s -> route(s, "legacy")),
                        Map.of("feasibility", "feasibility", "clarify_diagnostic", "clarify_diagnostic"))
                .addEdge("clarify_diagnostic", "map_terminal")
                .addConditionalEdges("feasibility", edge_async(s -> route(s, "feasibility")),
                        Map.of("execute", "execute", "map_terminal", "map_terminal"))
                .addConditionalEdges("execute", edge_async(s -> route(s, "execute")),
                        Map.of("catalog", "catalog", "reflect", "reflect", "map_terminal", "map_terminal"))
                .addEdge("reflect", "plan")
                .addEdge("catalog", "map_slots")
                .addEdge("map_slots", "events")
                .addEdge("events", "report")
                .addEdge("report", "narrative")
                .addEdge("narrative", "warehouse")
                .addEdge("warehouse", "finalize")
                .addEdge("map_terminal", END)
                .addEdge("finalize", END)
                .compile(askWorkflowGraphCompileConfig);
    }

    private static String route(OverAllState state, String node) {
        AskWorkflowGraphState wf = workflow(state);
        String r = wf.getRoute();
        return switch (node) {
            case "resume_gate" -> switch (r) {
                case "jump_plan" -> "plan";
                case "jump_evidence" -> "evidence";
                case "jump_intent" -> "intent";
                default -> "boundary";
            };
            case "boundary" -> switch (r) {
                case "legacy_plan" -> "legacy_plan";
                case "v2" -> "intent";
                default -> "map_terminal";
            };
            case "legacy_plan" -> switch (r) {
                case "execute" -> "execute";
                case "verified", "clarify" -> "map_terminal";
                default -> "map_terminal";
            };
            case "intent" -> "clarify".equals(r) ? "map_terminal" : "evidence";
            case "evidence" -> "clarify_diagnostic".equals(r) ? "clarify_diagnostic" : "plan";
            case "plan" -> "feasibility".equals(r) ? "feasibility" : "join";
            case "join" -> "feasibility".equals(r) ? "feasibility" : "legacy";
            case "legacy" -> "feasibility".equals(r) ? "feasibility" : "clarify_diagnostic";
            case "feasibility" -> "execute".equals(r) ? "execute" : "map_terminal";
            case "execute" -> switch (r) {
                case "continue" -> "catalog";
                case "replan_execute" -> "reflect";
                default -> "map_terminal";
            };
            default -> "map_terminal";
        };
    }

    private Map<String, Object> resumeGate(OverAllState state) {
        AskWorkflowGraphState wf = workflow(state);
        coreNodes.resumeGate(wf);
        return patch(wf, state);
    }

    private Map<String, Object> boundary(OverAllState state) {
        AskWorkflowGraphState wf = workflow(state);
        coreNodes.boundary(wf);
        return patch(wf, state);
    }

    private Map<String, Object> legacyPlan(OverAllState state) {
        AskWorkflowGraphState wf = workflow(state);
        coreNodes.legacyPlan(wf);
        return patch(wf, state);
    }

    private Map<String, Object> intent(OverAllState state) {
        coreNodes.intent(workflow(state));
        return patch(workflow(state), state);
    }

    private Map<String, Object> evidence(OverAllState state) {
        coreNodes.evidence(workflow(state));
        return patch(workflow(state), state);
    }

    private Map<String, Object> reflect(OverAllState state) {
        coreNodes.reflectPlan(workflow(state));
        return patch(workflow(state), state);
    }

    private Map<String, Object> plan(OverAllState state) {
        coreNodes.planValidate(workflow(state));
        return patch(workflow(state), state);
    }

    private Map<String, Object> join(OverAllState state) {
        coreNodes.joinPlan(workflow(state));
        return patch(workflow(state), state);
    }

    private Map<String, Object> legacy(OverAllState state) {
        coreNodes.legacyFallback(workflow(state));
        return patch(workflow(state), state);
    }

    private Map<String, Object> clarifyDiagnostic(OverAllState state) {
        coreNodes.clarifyDiagnostic(workflow(state));
        workflow(state).setRoute("clarify");
        return patch(workflow(state), state);
    }

    private Map<String, Object> feasibility(OverAllState state) {
        coreNodes.feasibility(workflow(state));
        return patch(workflow(state), state);
    }

    private Map<String, Object> execute(OverAllState state) {
        coreNodes.executeSql(workflow(state));
        return patch(workflow(state), state);
    }

    private Map<String, Object> catalog(OverAllState state) {
        coreNodes.semanticCatalog(workflow(state));
        return patch(workflow(state), state);
    }

    private Map<String, Object> mapTerminal(OverAllState state) {
        AskWorkflowGraphState wf = workflow(state);
        AskWorkflowHarnessContext harness = harness(state);
        facadeNodes.mapTerminal(wf, harness);
        return patch(wf, state);
    }

    private Map<String, Object> mapSlots(OverAllState state) {
        AskWorkflowGraphState wf = workflow(state);
        facadeNodes.mapSlots(wf, harness(state));
        return patch(wf, state);
    }

    private Map<String, Object> events(OverAllState state) {
        AskWorkflowGraphState wf = workflow(state);
        facadeNodes.buildEvents(wf, harness(state));
        return patch(wf, state);
    }

    private Map<String, Object> report(OverAllState state) {
        AskWorkflowGraphState wf = workflow(state);
        facadeNodes.persistReport(wf, harness(state));
        return patch(wf, state);
    }

    private Map<String, Object> narrative(OverAllState state) {
        AskWorkflowGraphState wf = workflow(state);
        facadeNodes.narrativeLlm(wf, harness(state));
        return patch(wf, state);
    }

    private Map<String, Object> warehouse(OverAllState state) {
        AskWorkflowGraphState wf = workflow(state);
        facadeNodes.warehouseCommands(wf, harness(state));
        return patch(wf, state);
    }

    private Map<String, Object> finalizeNode(OverAllState state) {
        AskWorkflowGraphState wf = workflow(state);
        facadeNodes.finalizeResponse(wf, harness(state));
        return patch(wf, state);
    }

    private static Map<String, Object> patch(AskWorkflowGraphState wf, OverAllState state) {
        return Map.of("workflow", wf, "harness", harness(state));
    }

    static AskWorkflowGraphState workflow(OverAllState state) {
        return state.value("workflow", AskWorkflowGraphState.class).orElseThrow();
    }

    static AskWorkflowHarnessContext harness(OverAllState state) {
        return state.value("harness", AskWorkflowHarnessContext.class).orElseThrow();
    }

    public static Map<String, Object> initialState(AgentRequest request, AskWorkflowGraphState workflow) {
        return Map.of(
                "workflow", workflow,
                "harness", new AskWorkflowHarnessContext(request));
    }
}