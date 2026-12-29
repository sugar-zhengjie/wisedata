package com.wisedata.core.semantic.osi;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.wisedata.common.context.ProjectContextHolder;
import com.wisedata.core.catalog.LineageService;
import com.wisedata.core.dataset.DatasetService;
import com.wisedata.core.entity.CatLineageEdge;
import com.wisedata.core.entity.DsDataset;
import com.wisedata.core.entity.SemDerivedDataset;
import com.wisedata.core.entity.SemMetric;
import com.wisedata.core.mapper.SemDerivedDatasetMapper;
import com.wisedata.core.mapper.SemMetricMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Service
@RequiredArgsConstructor
public class SemanticModelGraphService {

    private final SemDerivedDatasetMapper derivedDatasetMapper;
    private final SemMetricMapper metricMapper;
    private final DatasetService datasetService;
    private final LineageService lineageService;

    public Map<String, Object> modelGraph() {
        long projectId = ProjectContextHolder.requireProjectId();
        List<Map<String, Object>> nodes = new ArrayList<>();
        List<Map<String, Object>> edges = new ArrayList<>();

        for (SemDerivedDataset d : derivedDatasetMapper.selectList(new LambdaQueryWrapper<SemDerivedDataset>()
                .eq(SemDerivedDataset::getProjectId, projectId))) {
            nodes.add(node("derived_dataset", d.getId(), d.getName(), d.getCode()));
            if (d.getMaterializedDatasetId() != null) {
                DsDataset ds = datasetService.getById(d.getMaterializedDatasetId());
                if (ds != null) {
                    nodes.add(node("dataset", ds.getId(), ds.getName(), ds.getCode()));
                    edges.add(edge("derived_dataset", d.getId(), "dataset", ds.getId(), "materializes"));
                }
            }
        }
        for (SemMetric m : metricMapper.selectList(new LambdaQueryWrapper<SemMetric>()
                .eq(SemMetric::getProjectId, projectId))) {
            nodes.add(node("metric", m.getId(), m.getName(), m.getCode()));
            if (m.getDerivedDatasetId() != null) {
                edges.add(edge("metric", m.getId(), "derived_dataset", m.getDerivedDatasetId(), "defined_on"));
            } else if (m.getSourceDatasetId() != null) {
                edges.add(edge("metric", m.getId(), "dataset", m.getSourceDatasetId(), "bound_to"));
            }
        }
        for (CatLineageEdge le : lineageService.list()) {
            if (le.getProjectId() != null && le.getProjectId() != projectId) {
                continue;
            }
            Map<String, Object> e = new LinkedHashMap<>();
            e.put("from", le.getFromRef());
            e.put("to", le.getToRef());
            e.put("type", le.getEdgeType());
            e.put("kind", "warehouse_lineage");
            edges.add(e);
        }
        return Map.of("nodes", nodes, "edges", edges);
    }

    private static Map<String, Object> node(String type, Long id, String label, String code) {
        Map<String, Object> n = new LinkedHashMap<>();
        n.put("type", type);
        n.put("id", id);
        n.put("label", label);
        n.put("code", code);
        return n;
    }

    private static Map<String, Object> edge(String fromType, Long fromId, String toType, Long toId, String relation) {
        Map<String, Object> e = new LinkedHashMap<>();
        e.put("fromType", fromType);
        e.put("fromId", fromId);
        e.put("toType", toType);
        e.put("toId", toId);
        e.put("relation", relation);
        return e;
    }
}