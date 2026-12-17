package com.wisedata.etl.planning;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.wisedata.common.enums.EtlNodeType;
import com.wisedata.core.model.AiModelRegistry;
import com.wisedata.core.warehouse.dto.WarehouseBuildPlan;
import com.wisedata.etl.flow.FlowDraftGenerator;
import com.wisedata.etl.flow.dto.FlowEdgeRequest;
import com.wisedata.etl.flow.dto.FlowNodeRequest;
import com.wisedata.etl.flow.dto.FlowSaveRequest;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.chat.messages.SystemMessage;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;

@Slf4j
@Service
@RequiredArgsConstructor
public class EtlFlowPlannerAgent {

    private final AiModelRegistry modelRegistry;
    private final ObjectMapper objectMapper;
    private final FlowDraftGenerator flowDraftGenerator;

    public PlannerResult draftGraph(String userMessage, WarehouseBuildPlan plan, EtlPlanningContext context,
                                    FlowSaveRequest currentGraph, String flowName) {
        try {
            ChatModel chat = modelRegistry.getChatModel();
            String system = """
                    你是 ETL 流程设计助手。根据用户目标、数仓规划与数据集上下文，输出严格 JSON（不要 markdown）。
                    节点类型仅限：INPUT, OUTPUT，以及加工节点
                    SELECT_COLUMNS, FILTER_ROWS, DEDUPLICATE, GROUP_AGGREGATE, JOIN, FILL_NULL, REPLACE_VALUES, ADD_COLUMN, MERGE_COLUMNS, UNION_ROWS,
                    ROW_TO_COLUMN, COLUMN_TO_ROW, SORT_ROWS, MATRIX_TRANSPOSE。
                    INPUT 绑定 inputDatasetRefs（JSON 数组如 "[1,2]"）；OUTPUT 必须有 targetLayer、outputDatasetCode。
                    加工节点写 prompt 描述业务规则；不要用已废弃的 CLEAN/NORMALIZE/PASS。
                    结构：{"name":"...","description":"...","nodes":[...],"edges":[{"fromNodeKey":"","toNodeKey":""}]}
                    每个 node 含：nodeKey, nodeName, nodeType, positionX, positionY, inputDatasetRefs, prompt, targetLayer, outputDatasetCode。
                    """;
            String user = objectMapper.writeValueAsString(java.util.Map.of(
                    "userMessage", userMessage,
                    "warehousePlan", plan,
                    "context", context,
                    "currentGraph", currentGraph != null ? currentGraph : java.util.Map.of()));
            String raw = chat.call(new Prompt(List.of(new SystemMessage(system), new UserMessage(user))))
                    .getResult().getOutput().getText();
            FlowSaveRequest parsed = parseFlowSave(raw, flowName);
            List<String> warnings = new ArrayList<>();
            warnings.add("LLM 构图");
            return new PlannerResult(parsed, warnings, plan.getClarifyHint());
        } catch (Exception e) {
            log.warn("ETL planner LLM failed, using template fallback: {}", e.getMessage());
            FlowSaveRequest fallback = flowDraftGenerator.fromPlan(
                    flowName != null ? flowName : "ai-draft",
                    plan,
                    userMessage);
            List<String> warnings = new ArrayList<>();
            warnings.add("已回退到模板构图：" + e.getMessage());
            return new PlannerResult(fallback, warnings, plan.getClarifyHint());
        }
    }

    private FlowSaveRequest parseFlowSave(String raw, String flowName) throws Exception {
        String json = extractJson(raw);
        JsonNode root = objectMapper.readTree(json);
        FlowSaveRequest req = new FlowSaveRequest();
        req.setName(root.has("name") ? root.get("name").asText() : flowName);
        req.setDescription(root.has("description") ? root.get("description").asText() : null);
        List<FlowNodeRequest> nodes = new ArrayList<>();
        if (root.has("nodes") && root.get("nodes").isArray()) {
            for (JsonNode n : root.get("nodes")) {
                FlowNodeRequest node = objectMapper.treeToValue(n, FlowNodeRequest.class);
                if (node.getNodeType() != null) {
                    EtlNodeType.from(node.getNodeType());
                }
                nodes.add(node);
            }
        }
        List<FlowEdgeRequest> edges = new ArrayList<>();
        if (root.has("edges") && root.get("edges").isArray()) {
            for (JsonNode e : root.get("edges")) {
                edges.add(objectMapper.treeToValue(e, FlowEdgeRequest.class));
            }
        }
        req.setNodes(nodes);
        req.setEdges(edges);
        if (nodes.isEmpty()) {
            throw new IllegalStateException("empty nodes");
        }
        return req;
    }

    private static String extractJson(String raw) {
        if (raw == null) {
            throw new IllegalArgumentException("empty response");
        }
        int start = raw.indexOf('{');
        int end = raw.lastIndexOf('}');
        if (start < 0 || end <= start) {
            throw new IllegalArgumentException("no json object");
        }
        return raw.substring(start, end + 1);
    }

    public record PlannerResult(FlowSaveRequest graph, List<String> warnings, String clarifyHint) {
    }
}