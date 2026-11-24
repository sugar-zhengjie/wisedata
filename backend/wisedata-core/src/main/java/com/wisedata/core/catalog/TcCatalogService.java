package com.wisedata.core.catalog;

import com.wisedata.core.entity.CatLineageEdge;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class TcCatalogService {

    private final VolumeCatalogService volumeCatalogService;
    private final TableCatalogService tableCatalogService;
    private final ModelCatalogService modelCatalogService;
    private final ExternalCatalogService externalCatalogService;
    private final LineageService lineageService;

    public Map<String, Object> overview() {
        Map<String, Object> m = new HashMap<>();
        m.put("tables", tableCatalogService.list().size());
        m.put("volumes", volumeCatalogService.listVolumes().size());
        m.put("models", modelCatalogService.list().size());
        m.put("externalMirrors", externalCatalogService.list().size());
        m.put("lineageEdges", lineageService.list().size());
        return m;
    }

    public Map<String, Object> lineageGraph() {
        List<CatLineageEdge> edges = lineageService.list();
        List<Map<String, Object>> nodes = edges.stream()
                .flatMap(e -> List.of(e.getFromRef(), e.getToRef()).stream())
                .distinct()
                .map(ref -> Map.<String, Object>of("id", ref, "label", ref))
                .collect(Collectors.toList());
        List<Map<String, Object>> graphEdges = edges.stream()
                .map(e -> Map.<String, Object>of(
                        "from", e.getFromRef(),
                        "to", e.getToRef(),
                        "type", e.getEdgeType()))
                .toList();
        return Map.of("nodes", nodes, "edges", graphEdges, "list", edges);
    }
}