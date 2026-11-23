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

@Component
public class FlowDraftGenerator {

    public FlowSaveRequest fromPlan(String flowName, WarehouseBuildPlan plan, String userPrompt) {
        FlowSaveRequest req = new FlowSaveRequest();
        req.setName(flowName != null ? flowName : "auto-" + plan.getAction().toLowerCase());
        req.setDescription("Auto draft from warehouse plan " + plan.getAction());
        List<FlowNodeRequest> nodes = new ArrayList<>();
        List<FlowEdgeRequest> edges = new ArrayList<>();
        String startRefs = plan.getStartDatasetId() != null ? "[" + plan.getStartDatasetId() + "]" : "[]";
        if ("FULL".equals(plan.getAction()) || "PARTIAL".equals(plan.getAction())) {
            nodes.add(node("normalize", "口径澄清", EtlNodeType.NORMALIZE.name(), startRefs,
                    userPrompt, DatasetLayer.ODS.name(), null, 0, 0));
            nodes.add(node("dwd_clean", "DWD 清洗", EtlNodeType.CLEAN.name(), "[]",
                    userPrompt, DatasetLayer.DWD.name(), "dwd_auto", 200, 0));
            edges.add(edge("normalize", "dwd_clean"));
            if (plan.getMissingLayers() == null || plan.getMissingLayers().contains("DWS")
                    || "FULL".equals(plan.getAction())) {
                nodes.add(node("dws_agg", "DWS 汇总", EtlNodeType.CLEAN.name(), "[]",
                        userPrompt, DatasetLayer.DWS.name(), "dws_auto", 400, 0));
                edges.add(edge("dwd_clean", "dws_agg"));
                nodes.add(node("ads_out", "ADS 输出", EtlNodeType.CLEAN.name(), "[]",
                        userPrompt, DatasetLayer.ADS.name(), "ads_auto", 600, 0));
                edges.add(edge("dws_agg", "ads_out"));
            }
        }
        req.setNodes(nodes);
        req.setEdges(edges);
        return req;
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