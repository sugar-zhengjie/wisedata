package com.wisedata.core.graph;

import com.wisedata.common.enums.DatasetLayer;
import com.wisedata.common.context.ProjectContextHolder;
import com.wisedata.core.catalog.LineageService;
import com.wisedata.core.entity.*;
import com.wisedata.core.knowledge.BusinessKnowledgeService;
import com.wisedata.core.mapper.*;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.*;

@Service
@RequiredArgsConstructor
public class ProjectGraphService {

    private final DsDatasetMapper datasetMapper;
    private final SemEntityMapper entityMapper;
    private final SemMetricMapper metricMapper;
    private final SemBindingMapper bindingMapper;
    private final SemGraphEdgeMapper graphEdgeMapper;
    private final BusinessKnowledgeService businessKnowledgeService;
    private final LineageService lineageService;

    public Map<String, Object> odsSemanticGraph() {
        long projectId = ProjectContextHolder.requireProjectId();
        List<Map<String, Object>> nodes = new ArrayList<>();
        List<Map<String, Object>> edges = new ArrayList<>();

        List<DsDataset> ods = datasetMapper.selectList(new LambdaQueryWrapper<DsDataset>()
                .eq(DsDataset::getProjectId, projectId)
                .eq(DsDataset::getLayer, DatasetLayer.ODS.name()));
        for (DsDataset ds : ods) {
            nodes.add(node("dataset", ds.getId(), ds.getName() + " (ODS)", ds.getCode()));
        }
        List<SemEntity> entities = entityMapper.selectList(new LambdaQueryWrapper<SemEntity>()
                .eq(SemEntity::getProjectId, projectId));
        for (SemEntity e : entities) {
            nodes.add(node("entity", e.getId(), e.getName(), e.getCode()));
        }
        List<SemMetric> metrics = metricMapper.selectList(new LambdaQueryWrapper<SemMetric>()
                .eq(SemMetric::getProjectId, projectId));
        for (SemMetric m : metrics) {
            nodes.add(node("metric", m.getId(), m.getName(), m.getCode()));
        }
        for (BizKnowledgeTerm t : businessKnowledgeService.list()) {
            nodes.add(node("term", t.getId(), t.getTerm(), t.getTerm()));
            if (t.getDatasetId() != null) {
                edges.add(edge("term", t.getId(), "dataset", t.getDatasetId(), "maps_to"));
            }
        }
        List<SemBinding> bindings = bindingMapper.selectList(null);
        for (SemBinding b : bindings) {
            if ("ENTITY".equals(b.getLogicalType()) && b.getDatasetId() != null) {
                edges.add(edge("entity", b.getLogicalId(), "dataset", b.getDatasetId(), "binds"));
            }
        }
        graphEdgeMapper.selectList(new LambdaQueryWrapper<SemGraphEdge>().eq(SemGraphEdge::getProjectId, projectId))
                .forEach(ge -> edges.add(edge(ge.getFromType(), ge.getFromId(), ge.getToType(), ge.getToId(), ge.getRelation())));

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("nodes", dedupeNodes(nodes));
        result.put("edges", edges);
        return result;
    }

    public Map<String, Object> lineageGraph() {
        List<Map<String, Object>> nodes = new LinkedHashSetHolder();
        List<Map<String, Object>> edges = new ArrayList<>();
        for (CatLineageEdge e : lineageService.list()) {
            String from = e.getFromRef();
            String to = e.getToRef();
            nodes.add(simpleNode(from));
            nodes.add(simpleNode(to));
            Map<String, Object> edge = new LinkedHashMap<>();
            edge.put("from", from);
            edge.put("to", to);
            edge.put("type", e.getEdgeType());
            edges.add(edge);
        }
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("nodes", nodes);
        result.put("edges", edges);
        return result;
    }

    private static Map<String, Object> node(String type, Long id, String label, String code) {
        Map<String, Object> n = new LinkedHashMap<>();
        n.put("id", type + ":" + id);
        n.put("type", type);
        n.put("refId", id);
        n.put("label", label);
        n.put("code", code);
        return n;
    }

    private static Map<String, Object> edge(String fromType, Long fromId, String toType, Long toId, String relation) {
        Map<String, Object> e = new LinkedHashMap<>();
        e.put("from", fromType + ":" + fromId);
        e.put("to", toType + ":" + toId);
        e.put("relation", relation);
        return e;
    }

    private static Map<String, Object> simpleNode(String ref) {
        Map<String, Object> n = new LinkedHashMap<>();
        n.put("id", ref);
        n.put("label", ref);
        return n;
    }

    private static List<Map<String, Object>> dedupeNodes(List<Map<String, Object>> nodes) {
        Map<String, Map<String, Object>> uniq = new LinkedHashMap<>();
        for (Map<String, Object> n : nodes) {
            uniq.put(String.valueOf(n.get("id")), n);
        }
        return new ArrayList<>(uniq.values());
    }

    /** mutable list with unique refs for lineage */
    private static class LinkedHashSetHolder extends ArrayList<Map<String, Object>> {
        private final Set<String> seen = new HashSet<>();

        @Override
        public boolean add(Map<String, Object> n) {
            String id = String.valueOf(n.get("id"));
            if (seen.contains(id)) {
                return false;
            }
            seen.add(id);
            return super.add(n);
        }
    }
}