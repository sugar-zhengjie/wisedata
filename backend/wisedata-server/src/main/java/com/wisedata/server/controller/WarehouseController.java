package com.wisedata.server.controller;

import com.wisedata.common.web.R;
import com.wisedata.core.warehouse.WarehouseReuseService;
import com.wisedata.core.warehouse.dto.WarehouseBuildPlan;
import com.wisedata.etl.flow.EtlFlowAiService;
import com.wisedata.etl.flow.dto.EtlAiDraftRequest;
import com.wisedata.server.warehouse.WarehouseAskService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/warehouse")
@RequiredArgsConstructor
public class WarehouseController {

    private final WarehouseReuseService warehouseReuseService;
    private final EtlFlowAiService etlFlowAiService;
    private final WarehouseAskService warehouseAskService;
    private final com.wisedata.core.knowledge.HybridKnowledgeRetriever hybridKnowledgeRetriever;

    @PostMapping("/plan")
    public R<WarehouseBuildPlan> plan(@RequestBody Map<String, String> body) {
        return R.ok(warehouseReuseService.plan(body.get("message")));
    }

    @PostMapping("/ask")
    public R<com.wisedata.harness.facade.AgentResponse> ask(@RequestBody Map<String, String> body) {
        return R.ok(warehouseAskService.handle(body.get("message"), body.getOrDefault("sessionId", "api")));
    }

    @PostMapping("/flows/draft-from-plan")
    public R<Object> draftFromPlan(@RequestBody Map<String, Object> body) {
        EtlAiDraftRequest req = new EtlAiDraftRequest();
        req.setMessage(String.valueOf(body.getOrDefault("message", "")));
        if (body.get("name") != null) {
            req.setName(String.valueOf(body.get("name")));
        }
        Object ids = body.get("inputDatasetIds");
        if (ids instanceof List<?> list) {
            req.setDatasetIds(list.stream()
                    .filter(Number.class::isInstance)
                    .map(n -> ((Number) n).longValue())
                    .toList());
        }
        return R.ok(etlFlowAiService.draftFromAi(req).getFlow());
    }

    @GetMapping("/rag/debug")
    public R<Object> ragDebug(@RequestParam String query) {
        return R.ok(hybridKnowledgeRetriever.retrieve(query, null, null));
    }
}