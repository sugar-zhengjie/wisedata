package com.wisedata.etl.flow;

import com.wisedata.etl.flow.dto.FlowEdgeRequest;
import com.wisedata.etl.flow.dto.FlowNodeRequest;
import com.wisedata.etl.flow.dto.FlowSaveRequest;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class FlowGraphLogicHasherTest {

    @Test
    void sameLogicSameHash() {
        FlowSaveRequest a = request("prompt-a", "DWD", "sales_detail");
        FlowSaveRequest b = request("prompt-a", "DWD", "sales_detail");
        assertThat(FlowGraphLogicHasher.hash(a)).isEqualTo(FlowGraphLogicHasher.hash(b));
    }

    @Test
    void layerChangeDifferentHash() {
        FlowSaveRequest a = request("p", "DWD", "sales_detail");
        FlowSaveRequest b = request("p", "DWS", "sales_detail");
        assertThat(FlowGraphLogicHasher.hash(a)).isNotEqualTo(FlowGraphLogicHasher.hash(b));
    }

    private static FlowSaveRequest request(String prompt, String layer, String code) {
        FlowNodeRequest node = new FlowNodeRequest();
        node.setNodeKey("n1");
        node.setNodeName("清洗");
        node.setNodeType("FILTER_ROWS");
        node.setPrompt(prompt);
        node.setTargetLayer(layer);
        node.setOutputDatasetCode(code);
        FlowEdgeRequest edge = new FlowEdgeRequest();
        edge.setFromNodeKey("n0");
        edge.setToNodeKey("n1");
        FlowSaveRequest req = new FlowSaveRequest();
        req.setName("t");
        req.setNodes(List.of(node));
        req.setEdges(List.of(edge));
        return req;
    }
}