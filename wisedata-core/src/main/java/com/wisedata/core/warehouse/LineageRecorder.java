package com.wisedata.core.warehouse;

import com.wisedata.common.context.ProjectContextHolder;
import com.wisedata.core.catalog.LineageService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.List;

@Service
@RequiredArgsConstructor
public class LineageRecorder {

    public static final String EDGE_DERIVES = "DERIVES";
    public static final String EDGE_PRODUCED_BY = "PRODUCED_BY";

    private final LineageService lineageService;

    public void linkDatasets(Long fromDatasetId, Long toDatasetId) {
        if (fromDatasetId == null || toDatasetId == null) {
            return;
        }
        lineageService.addEdge(datasetRef(fromDatasetId), datasetRef(toDatasetId), EDGE_DERIVES);
    }

    public void producedByFlowNode(Long flowId, String nodeKey, Long datasetId) {
        if (datasetId == null) {
            return;
        }
        lineageService.addEdge(flowNodeRef(flowId, nodeKey), datasetRef(datasetId), EDGE_PRODUCED_BY);
    }

    public void linkManyToOne(List<Long> upstreamDatasetIds, Long toDatasetId) {
        if (upstreamDatasetIds == null || toDatasetId == null) {
            return;
        }
        for (Long from : upstreamDatasetIds) {
            linkDatasets(from, toDatasetId);
        }
    }

    public static String datasetRef(Long datasetId) {
        return "dataset:" + datasetId;
    }

    public static String flowNodeRef(Long flowId, String nodeKey) {
        return "flow:" + flowId + "/node:" + nodeKey + "/project:" + ProjectContextHolder.requireProjectId();
    }
}