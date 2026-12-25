package com.wisedata.etl.planning;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.wisedata.etl.flow.EtlFlowNodeFieldSanitizer;
import com.wisedata.etl.flow.EtlNodeConfigValidator;
import com.wisedata.etl.flow.EtlNodeConfigNormalizer;
import com.wisedata.common.enums.EtlNodeType;
import com.wisedata.core.model.AiModelRegistry;
import com.wisedata.core.warehouse.dto.WarehouseBuildPlan;
import com.wisedata.etl.flow.FlowDraftGenerator;
import com.wisedata.etl.flow.dto.FlowEdgeRequest;
import com.wisedata.etl.flow.dto.FlowNodeRequest;
import com.wisedata.etl.flow.dto.FlowSaveRequest;
import org.springframework.util.StringUtils;
import com.wisedata.common.observability.StepTimings;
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
        return draftGraph(userMessage, plan, context, currentGraph, flowName, null);
    }

    public PlannerResult draftGraph(String userMessage, WarehouseBuildPlan plan, EtlPlanningContext context,
                                    FlowSaveRequest currentGraph, String flowName, String traceId) {
        return draftGraph(userMessage, plan, context, currentGraph, flowName, traceId, false);
    }

    public PlannerResult draftGraph(String userMessage, WarehouseBuildPlan plan, EtlPlanningContext context,
                                    FlowSaveRequest currentGraph, String flowName, String traceId,
                                    boolean fullReplace) {
        try {
            long modelStart = StepTimings.start();
            ChatModel chat = modelRegistry.getChatModel();
            if (traceId != null) {
                StepTimings.logStep(log, traceId, "planner_resolve_model", modelStart);
            }
            String system = plannerSystemPrompt() + EtlNodeStructuredConfigPrompt.block();
            java.util.Map<String, Object> userPayload = new java.util.LinkedHashMap<>();
            userPayload.put("userMessage", userMessage);
            userPayload.put("warehousePlan", plan);
            userPayload.put("context", context);
            userPayload.put("fullReplace", fullReplace);
            if (fullReplace) {
                userPayload.put("instruction",
                        "从零生成全新 DAG，忽略任何历史节点；每个加工节点必须带可执行的 nodeConfigJson（executionMode=STRUCTURED）。");
                userPayload.put("currentGraph", java.util.Map.of());
            } else {
                userPayload.put("currentGraph", currentGraph != null ? currentGraph : java.util.Map.of());
            }
            String user = objectMapper.writeValueAsString(userPayload);
            long llmStart = StepTimings.start();
            String raw = chat.call(new Prompt(List.of(new SystemMessage(system), new UserMessage(user))))
                    .getResult().getOutput().getText();
            if (traceId != null) {
                StepTimings.logStep(log, traceId, "planner_llm_call", llmStart);
            }
            long parseStart = StepTimings.start();
            FlowSaveRequest parsed = parseFlowSave(raw, flowName);
            if (traceId != null) {
                StepTimings.logStep(log, traceId, "planner_parse_json", parseStart,
                        "nodes=" + (parsed.getNodes() != null ? parsed.getNodes().size() : 0));
            }
            EtlNodeConfigNormalizer.applyDefaults(parsed);
            if (!flowDraftGenerator.satisfiesLayerOutputs(parsed, plan)) {
                FlowSaveRequest layered = flowDraftGenerator.fromPlan(
                        flowName != null ? flowName : "ai-draft", plan, userMessage);
                EtlNodeConfigNormalizer.applyDefaults(layered);
                List<String> warnings = new ArrayList<>();
                warnings.add("模型结果没有按分层给出输出节点，已改为 DWD/DWS/ADS 模板链路（已填入结构化骨架，请在画布补全列名与条件）");
                warnings.addAll(warnMissingStructuredConfig(layered));
                return new PlannerResult(layered, warnings, plan.getClarifyHint());
            }
            List<String> warnings = new ArrayList<>();
            warnings.add("LLM 构图");
            warnings.addAll(warnMissingStructuredConfig(parsed));
            return new PlannerResult(parsed, warnings, plan.getClarifyHint());
        } catch (Exception e) {
            log.warn("ETL planner LLM failed, using template fallback: {}", e.getMessage());
            long fallbackStart = StepTimings.start();
            FlowSaveRequest fallback = flowDraftGenerator.fromPlan(
                    flowName != null ? flowName : "ai-draft",
                    plan,
                    userMessage);
            EtlNodeConfigNormalizer.applyDefaults(fallback);
            if (traceId != null) {
                StepTimings.logStep(log, traceId, "planner_template_fallback", fallbackStart);
            }
            List<String> warnings = new ArrayList<>();
            warnings.add("已回退到模板构图：" + e.getMessage());
            warnings.add("已为模板节点写入结构化骨架，请在画布补全列名、条件与聚合字段");
            warnings.addAll(warnMissingStructuredConfig(fallback));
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
                nodes.add(parseFlowNode(n));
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
        EtlFlowNodeFieldSanitizer.normalizeGraph(req);
        return req;
    }

    private FlowNodeRequest parseFlowNode(JsonNode n) throws Exception {
        JsonNode cfgField = n.get("nodeConfigJson");
        JsonNode refsField = n.get("inputDatasetRefs");
        ObjectNode withoutCfg = n instanceof ObjectNode on
                ? on.deepCopy()
                : (ObjectNode) objectMapper.readTree(n.toString());
        withoutCfg.remove("nodeConfigJson");
        withoutCfg.remove("inputDatasetRefs");
        FlowNodeRequest node = objectMapper.treeToValue(withoutCfg, FlowNodeRequest.class);
        if (node.getNodeType() != null) {
            EtlNodeType.from(node.getNodeType());
        }
        if (cfgField != null && !cfgField.isNull()) {
            if (cfgField.isObject() || cfgField.isArray()) {
                node.setNodeConfigJson(objectMapper.writeValueAsString(cfgField));
            } else if (cfgField.isTextual()) {
                node.setNodeConfigJson(cfgField.asText());
            }
        }
        if (refsField != null && !refsField.isNull()) {
            if (refsField.isArray()) {
                node.setInputDatasetRefs(objectMapper.writeValueAsString(refsField));
            } else if (refsField.isNumber()) {
                node.setInputDatasetRefs("[" + refsField.asLong() + "]");
            } else if (refsField.isTextual()) {
                node.setInputDatasetRefs(refsField.asText());
            }
        }
        node.setInputDatasetRefs(EtlFlowNodeFieldSanitizer.sanitizeInputDatasetRefs(node.getInputDatasetRefs()));
        return node;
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

    private static List<String> warnMissingStructuredConfig(FlowSaveRequest graph) {
        List<String> warnings = new ArrayList<>();
        if (graph.getNodes() == null) {
            return warnings;
        }
        for (FlowNodeRequest n : graph.getNodes()) {
            if (!StringUtils.hasText(n.getNodeType())) {
                continue;
            }
            EtlNodeType type = EtlNodeType.from(n.getNodeType());
            if (!type.isTransform()) {
                continue;
            }
            if (!EtlNodeConfigValidator.isStructuredExecutable(type, n.getNodeConfigJson())) {
                String label = StringUtils.hasText(n.getNodeName()) ? n.getNodeName() : n.getNodeKey();
                warnings.add("节点「" + label + "」结构化配置不完整，请在画布补全 nodeConfigJson");
            }
        }
        return warnings;
    }

    private static String plannerSystemPrompt() {
        return """
                你是 ETL 流程设计助手。根据用户目标、数仓规划与数据集上下文，输出严格 JSON（不要 markdown）。
                节点类型仅限：INPUT, OUTPUT，以及加工节点
                SELECT_COLUMNS, FILTER_ROWS, DEDUPLICATE, GROUP_AGGREGATE, JOIN, FILL_NULL, REPLACE_VALUES, ADD_COLUMN, MERGE_COLUMNS, UNION_ROWS,
                ROW_TO_COLUMN, COLUMN_TO_ROW, SORT_ROWS, MATRIX_TRANSPOSE。
                可以有多个 INPUT 和多个 OUTPUT。多个来源数据集时，每个来源一个 INPUT，再用 JOIN 汇合。
                JOIN 下游加工节点引用右表列时列名必须为 r_ 加右表原列名（如 r_steroid_use_flag），禁止在 JOIN 之后仍写裸右表列名。
                拓扑上每一层节点的 nodeConfigJson 列名必须与上一层产出字段一致；若上一层已产出 r_grade3_ae_flag，其后所有节点只能写 r_grade3_ae_flag，不得写 grade3_ae_flag。
                问数建仓是分层链路，不是最后只留一个出口：规划里要落地的 DWD、DIM、DWS、ADS 每一层都要有加工节点，并各接一个 OUTPUT。
                OUTPUT 的 targetLayer 填该层（DWD/DIM/DWS/ADS），outputDatasetCode 用该层编码（如 dwd_auto、dws_auto、ads_auto）。
                OUTPUT 只负责把本层结果登记进数仓，后面不能再连节点。下一层加工从上一层加工节点连出，不要从 OUTPUT 往下连。
                至少要有 DWD 输出；目标到 DWS 或 ADS 时，DWS 或 ADS 也要有自己的输出节点。
                INPUT 绑定 inputDatasetRefs（JSON 数组，一个输入节点一个数据集，如 [1]）。
                加工节点必须带 nodeConfigJson（JSON 对象）与 prompt；不要用已废弃的 CLEAN/NORMALIZE/PASS。
                顶层 JSON 含 name、description、nodes、edges（fromNodeKey/toNodeKey）。
                每个 node 含：nodeKey, nodeName, nodeType, positionX, positionY, inputDatasetRefs, nodeConfigJson, prompt, targetLayer, outputDatasetCode。

                """;
    }

    public record PlannerResult(FlowSaveRequest graph, List<String> warnings, String clarifyHint) {
    }
}