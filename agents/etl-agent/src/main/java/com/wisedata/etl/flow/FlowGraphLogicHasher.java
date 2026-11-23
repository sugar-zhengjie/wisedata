package com.wisedata.etl.flow;

import com.wisedata.etl.flow.dto.FlowNodeRequest;
import com.wisedata.etl.flow.dto.FlowSaveRequest;
import org.springframework.util.DigestUtils;
import org.springframework.util.StringUtils;

import java.nio.charset.StandardCharsets;
import java.util.Comparator;
import java.util.List;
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

    private static String nodeLogic(FlowNodeRequest n) {
        return "n:" + n.getNodeKey()
                + ",type=" + n.getNodeType()
                + ",in=" + nullToEmpty(n.getInputDatasetRefs())
                + ",prompt=" + nullToEmpty(n.getPrompt())
                + ",layer=" + nullToEmpty(n.getTargetLayer())
                + ",ocode=" + nullToEmpty(n.getOutputDatasetCode());
    }

    private static String nullToEmpty(String v) {
        return v == null ? "" : v.trim();
    }
}