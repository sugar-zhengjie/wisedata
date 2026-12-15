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

@Component
public class FlowDraftGenerator {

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
            String last = "input";
            int x = 200;
            List<String> toBuild = plan.getBuildLayers() != null && !plan.getBuildLayers().isEmpty()
                    ? plan.getBuildLayers()
                    : (plan.getMissingLayers() != null ? plan.getMissingLayers() : List.of("DWD", "DWS", "ADS"));
            for (String layer : toBuild) {
                EtlNodeType transform = transformForLayer(layer);
                String key = layer.toLowerCase(Locale.ROOT) + "_" + transform.name().toLowerCase(Locale.ROOT);
                nodes.add(node(key, layerLabel(layer), transform.name(), "[]", userPrompt, null, null, x, 0));
                edges.add(edge(last, key));
                last = key;
                x += 200;
            }
            nodes.add(node("output", "输出登记", EtlNodeType.OUTPUT.name(), "[]",
                    null, sinkLayer, sinkCode, x + 200, 0));
            edges.add(edge(last, "output"));
        }
        req.setNodes(nodes);
        req.setEdges(edges);
        return req;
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
        return DatasetLayer.ADS.name();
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