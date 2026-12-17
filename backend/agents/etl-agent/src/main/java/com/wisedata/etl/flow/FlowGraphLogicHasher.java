package com.wisedata.etl.flow;

import com.wisedata.core.entity.EtlFlowEdge;
import com.wisedata.core.entity.EtlFlowNode;
import com.wisedata.etl.flow.dto.FlowNodeRequest;
import com.wisedata.etl.flow.dto.FlowSaveRequest;
import org.springframework.util.DigestUtils;
import org.springframework.util.StringUtils;

import java.nio.charset.StandardCharsets;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

public final class FlowGraphLogicHasher {

    private FlowGraphLogicHasher() {
    }

    public static String hash(FlowSaveRequest request) {
        StringBuilder sb = new StringBuilder();
        if (request.getOutputDatasetId() != null) {
            sb.append("out=").append(request.getOutputDatasetId()).append(';');
        }
        List<FlowNodeRequest> nodes = request.getNodes();
        if (nodes != null) {
            nodes.stream()
                    .sorted(Comparator.comparing(FlowNodeRequest::getNodeKey, Comparator.nullsLast(String::compareTo)))
                    .forEach(n -> sb.append(nodeLogic(n)).append('|'));
        }
        if (request.getEdges() != null) {
            request.getEdges().stream()
                    .sorted(Comparator.comparing(e -> e.getFromNodeKey() + "->" + e.getToNodeKey()))
                    .forEach(e -> sb.append("e:").append(e.getFromNodeKey()).append("->").append(e.getToNodeKey()).append('|'));
        }
        return DigestUtils.md5DigestAsHex(sb.toString().getBytes(StandardCharsets.UTF_8));
    }

    public static String hashGraph(List<EtlFlowNode> nodes, List<EtlFlowEdge> edges, Long outputDatasetId) {
        StringBuilder sb = new StringBuilder();
        if (outputDatasetId != null) {
            sb.append("out=").append(outputDatasetId).append(';');
        }
        if (nodes != null) {
            nodes.stream()
                    .sorted(Comparator.comparing(EtlFlowNode::getNodeKey, Comparator.nullsLast(String::compareTo)))
                    .forEach(n -> sb.append(nodeLogic(n)).append('|'));
        }
        if (edges != null) {
            edges.stream()
                    .sorted(Comparator.comparing(e -> e.getFromNodeKey() + "->" + e.getToNodeKey()))
                    .forEach(e -> sb.append("e:").append(e.getFromNodeKey()).append("->").append(e.getToNodeKey()).append('|'));
        }
        return DigestUtils.md5DigestAsHex(sb.toString().getBytes(StandardCharsets.UTF_8));
    }

    public static Map<String, String> nodeHashes(List<EtlFlowNode> nodes) {
        Map<String, String> map = new LinkedHashMap<>();
        if (nodes == null) {
            return map;
        }
        nodes.stream()
                .sorted(Comparator.comparing(EtlFlowNode::getNodeKey, Comparator.nullsLast(String::compareTo)))
                .forEach(n -> map.put(n.getNodeKey(), DigestUtils.md5DigestAsHex(
                        nodeLogic(n).getBytes(StandardCharsets.UTF_8))));
        return map;
    }

    public static String hashNode(EtlFlowNode n) {
        return DigestUtils.md5DigestAsHex(nodeLogic(n).getBytes(StandardCharsets.UTF_8));
    }

    private static String nodeLogic(FlowNodeRequest n) {
        return "n:" + n.getNodeKey()
                + ",type=" + n.getNodeType()
                + ",in=" + nullToEmpty(n.getInputDatasetRefs())
                + ",prompt=" + nullToEmpty(n.getPrompt())
                + ",cfg=" + nullToEmpty(n.getNodeConfigJson())
                + ",layer=" + nullToEmpty(n.getTargetLayer())
                + ",ocode=" + nullToEmpty(n.getOutputDatasetCode());
    }

    private static String nodeLogic(EtlFlowNode n) {
        return "n:" + n.getNodeKey()
                + ",type=" + n.getNodeType()
                + ",in=" + nullToEmpty(n.getInputDatasetRefs())
                + ",prompt=" + nullToEmpty(n.getPrompt())
                + ",cfg=" + nullToEmpty(n.getNodeConfigJson())
                + ",layer=" + nullToEmpty(n.getTargetLayer())
                + ",ocode=" + nullToEmpty(n.getOutputDatasetCode());
    }

    private static String nullToEmpty(String v) {
        return v == null ? "" : v.trim();
    }
}