package com.wisedata.etl.flow;

import com.wisedata.common.enums.DatasetLayer;
import com.wisedata.common.enums.EtlNodeType;
import com.wisedata.core.warehouse.dto.WarehouseBuildPlan;
import com.wisedata.etl.flow.dto.FlowEdgeRequest;
import com.wisedata.etl.flow.dto.FlowNodeRequest;
import com.wisedata.etl.flow.dto.FlowSaveRequest;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;

@Component
public class FlowDraftGenerator {

    /** 会登记成数仓表的分层。ODS 作为输入，不单独再做一个输出节点。 */
    private static final List<String> LAYER_ORDER = List.of("ODS", "DWD", "DIM", "DWS", "ADS");
    private static final Set<String> SINK_LAYERS = Set.of("DWD", "DIM", "DWS", "ADS");

    public FlowSaveRequest fromPlan(String flowName, WarehouseBuildPlan plan, String userPrompt) {
        FlowSaveRequest req = new FlowSaveRequest();
        req.setName(flowName != null ? flowName : "auto-" + plan.getAction().toLowerCase(Locale.ROOT));
        req.setDescription(describePlan(plan));
        List<FlowNodeRequest> nodes = new ArrayList<>();
        List<FlowEdgeRequest> edges = new ArrayList<>();
        String startRefs = plan.getStartDatasetId() != null ? "[" + plan.getStartDatasetId() + "]" : "[]";
        String sinkLayer = resolveSinkLayer(plan);
        String sinkCode = defaultCodeForLayer(sinkLayer);

        if ("REUSE".equals(plan.getAction())) {
            nodes.add(node("input", "数据输入", EtlNodeType.INPUT.name(), startRefs,
                    null, null, null, 0, 0));
            nodes.add(node("output", "输出登记", EtlNodeType.OUTPUT.name(), "[]",
                    null, plan.getStartLayer() != null ? plan.getStartLayer() : sinkLayer, sinkCode, 400, 0));
            edges.add(edge("input", "output"));
        } else if ("FULL".equals(plan.getAction()) || "PARTIAL".equals(plan.getAction())) {
            nodes.add(node("input", "数据输入", EtlNodeType.INPUT.name(), startRefs,
                    null, null, null, 0, 0));
            String previous = "input";
            int x = 240;
            for (String layer : sinkLayers(plan)) {
                EtlNodeType transform = transformForLayer(layer);
                String transformKey = layer.toLowerCase(Locale.ROOT) + "_" + transform.name().toLowerCase(Locale.ROOT);
                nodes.add(node(transformKey, layerLabel(layer), transform.name(), "[]", userPrompt, null, null, x, 0));
                edges.add(edge(previous, transformKey));
                String outputKey = "out_" + layer.toLowerCase(Locale.ROOT);
                nodes.add(node(outputKey, "输出 " + layer, EtlNodeType.OUTPUT.name(), "[]",
                        null, layer, defaultCodeForLayer(layer), x, 160));
                edges.add(edge(transformKey, outputKey));
                previous = transformKey;
                x += 240;
            }
        }
        req.setNodes(nodes);
        req.setEdges(edges);
        return req;
    }

    /**
     * 问数链路要落地的分层。ODS 是输入，DWD/DIM/DWS/ADS 各有自己的输出节点。
     * 输出节点只登记该层，下一层从加工节点继续往下走。
     */
    public List<String> sinkLayers(WarehouseBuildPlan plan) {
        if (plan == null || "REUSE".equals(plan.getAction())) {
            return List.of();
        }
        List<String> candidates = plan.getBuildLayers() != null && !plan.getBuildLayers().isEmpty()
                ? plan.getBuildLayers()
                : plan.getTargetLayers();
        List<String> sinks = new ArrayList<>();
        if (candidates != null) {
            for (String layer : candidates) {
                if (layer == null) {
                    continue;
                }
                String normalized = layer.trim().toUpperCase(Locale.ROOT);
                if (SINK_LAYERS.contains(normalized) && !sinks.contains(normalized)) {
                    sinks.add(normalized);
                }
            }
        }
        sinks.sort((a, b) -> Integer.compare(LAYER_ORDER.indexOf(a), LAYER_ORDER.indexOf(b)));
        if (sinks.isEmpty()) {
            return List.of("DWD", "DWS");
        }
        return sinks;
    }

    public boolean satisfiesLayerOutputs(FlowSaveRequest graph, WarehouseBuildPlan plan) {
        List<String> required = sinkLayers(plan);
        if (required.isEmpty()) {
            return true;
        }
        if (graph == null || graph.getNodes() == null) {
            return false;
        }
        List<String> present = new ArrayList<>();
        for (FlowNodeRequest node : graph.getNodes()) {
            if (node.getNodeType() == null || node.getTargetLayer() == null) {
                continue;
            }
            if (!EtlNodeType.OUTPUT.name().equalsIgnoreCase(node.getNodeType())) {
                continue;
            }
            String layer = node.getTargetLayer().trim().toUpperCase(Locale.ROOT);
            if (!present.contains(layer)) {
                present.add(layer);
            }
        }
        return present.containsAll(required);
    }

    private static EtlNodeType transformForLayer(String layer) {
        return switch (layer.toUpperCase(Locale.ROOT)) {
            case "DWS", "ADS" -> EtlNodeType.GROUP_AGGREGATE;
            case "DIM" -> EtlNodeType.SELECT_COLUMNS;
            case "ODS" -> EtlNodeType.SELECT_COLUMNS;
            default -> EtlNodeType.FILTER_ROWS;
        };
    }

    private static String resolveSinkLayer(WarehouseBuildPlan plan) {
        if (plan.getTargetLayers() != null && !plan.getTargetLayers().isEmpty()) {
            return plan.getTargetLayers().get(plan.getTargetLayers().size() - 1);
        }
        if (plan.getBuildLayers() != null && !plan.getBuildLayers().isEmpty()) {
            return plan.getBuildLayers().get(plan.getBuildLayers().size() - 1);
        }
        return DatasetLayer.DWS.name();
    }

    private static String defaultCodeForLayer(String layer) {
        if (layer == null) {
            return "auto_out";
        }
        return switch (layer.toUpperCase(Locale.ROOT)) {
            case "ODS" -> "ods_auto";
            case "DWD" -> "dwd_auto";
            case "DIM" -> "dim_auto";
            case "DWS" -> "dws_auto";
            case "ADS" -> "ads_auto";
            default -> "auto_out";
        };
    }

    private static String layerLabel(String layer) {
        return switch (layer.toUpperCase(Locale.ROOT)) {
            case "ODS" -> "ODS 贴源";
            case "DWD" -> "DWD 清洗";
            case "DIM" -> "DIM 维度";
            case "DWS" -> "DWS 汇总";
            case "ADS" -> "ADS 应用";
            default -> layer + " 加工";
        };
    }

    private static String describePlan(WarehouseBuildPlan plan) {
        StringBuilder sb = new StringBuilder("plan=").append(plan.getAction());
        if (plan.getTargetLayers() != null) {
            sb.append(" target=").append(plan.getTargetLayers());
        }
        if (plan.getReuseDatasetByLayer() != null && !plan.getReuseDatasetByLayer().isEmpty()) {
            sb.append(" reuse=").append(plan.getReuseDatasetByLayer());
        }
        if (plan.getBuildLayers() != null && !plan.getBuildLayers().isEmpty()) {
            sb.append(" build=").append(plan.getBuildLayers());
        }
        return sb.toString();
    }

    private static FlowNodeRequest node(String key, String name, String type, String inputRefs, String prompt,
                                        String layer, String outCode, int x, int y) {
        FlowNodeRequest n = new FlowNodeRequest();
        n.setNodeKey(key);
        n.setNodeName(name);
        n.setNodeType(type);
        n.setInputDatasetRefs(inputRefs);
        n.setPrompt(prompt);
        n.setTargetLayer(layer);
        n.setOutputDatasetCode(outCode);
        n.setPositionX(x);
        n.setPositionY(y);
        return n;
    }

    private static FlowEdgeRequest edge(String from, String to) {
        FlowEdgeRequest e = new FlowEdgeRequest();
        e.setFromNodeKey(from);
        e.setToNodeKey(to);
        return e;
    }
}