package com.wisedata.etl.flow;

import com.wisedata.core.warehouse.dto.WarehouseBuildPlan;
import com.wisedata.etl.flow.dto.FlowNodeRequest;
import com.wisedata.etl.flow.dto.FlowSaveRequest;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class FlowDraftGeneratorTest {

    private final FlowDraftGenerator generator = new FlowDraftGenerator();

    @Test
    void askFlowWritesEachWarehouseLayer() {
        WarehouseBuildPlan plan = WarehouseBuildPlan.builder()
                .action("PARTIAL")
                .startDatasetId(8L)
                .buildLayers(List.of("ODS", "DWD", "DWS"))
                .targetLayers(List.of("ODS", "DWD", "DWS"))
                .build();

        FlowSaveRequest graph = generator.fromPlan("问数建仓", plan, "统计文件夹");

        assertEquals(List.of("DWD", "DWS"), outputLayers(graph));
        assertTrue(edges(graph).contains("input->dwd_filter_rows"));
        assertTrue(edges(graph).contains("dwd_filter_rows->out_dwd"));
        assertTrue(edges(graph).contains("dwd_filter_rows->dws_group_aggregate"));
        assertTrue(edges(graph).contains("dws_group_aggregate->out_dws"));
        assertTrue(edges(graph).stream().noneMatch(edge -> edge.startsWith("out_")));
        assertEquals("DWD", outputNode(graph, "out_dwd").getTargetLayer());
        assertEquals("dwd_auto", outputNode(graph, "out_dwd").getOutputDatasetCode());
        assertEquals("DWS", outputNode(graph, "out_dws").getTargetLayer());
        assertEquals("dws_auto", outputNode(graph, "out_dws").getOutputDatasetCode());
    }

    @Test
    void adsChainKeepsDwdAndDwsOutputs() {
        WarehouseBuildPlan plan = WarehouseBuildPlan.builder()
                .action("FULL")
                .startDatasetId(1L)
                .buildLayers(List.of("DWD", "DWS", "ADS"))
                .build();

        FlowSaveRequest graph = generator.fromPlan("问数建仓", plan, "做看板");

        assertEquals(List.of("DWD", "DWS", "ADS"), outputLayers(graph));
        assertEquals("ads_auto", outputNode(graph, "out_ads").getOutputDatasetCode());
    }

    private static List<String> outputLayers(FlowSaveRequest graph) {
        return graph.getNodes().stream()
                .filter(node -> "OUTPUT".equals(node.getNodeType()))
                .map(FlowNodeRequest::getTargetLayer)
                .toList();
    }

    private static FlowNodeRequest outputNode(FlowSaveRequest graph, String key) {
        return graph.getNodes().stream().filter(node -> key.equals(node.getNodeKey())).findFirst().orElseThrow();
    }

    private static Set<String> edges(FlowSaveRequest graph) {
        return graph.getEdges().stream()
                .map(edge -> edge.getFromNodeKey() + "->" + edge.getToNodeKey())
                .collect(Collectors.toSet());
    }
}
