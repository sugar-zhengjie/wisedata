package com.wisedata.server.controller;

import com.wisedata.common.web.R;
import com.wisedata.core.warehouse.WarehouseReuseService;
import com.wisedata.core.warehouse.dto.WarehouseBuildPlan;
import com.wisedata.etl.flow.FlowDraftGenerator;
import com.wisedata.etl.flow.FlowService;
import com.wisedata.etl.flow.dto.FlowSaveRequest;
import com.wisedata.server.warehouse.WarehouseAskService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

@RestController
@RequestMapping("/api/warehouse")
@RequiredArgsConstructor
public class WarehouseController {

    private final WarehouseReuseService warehouseReuseService;
    private final FlowDraftGenerator flowDraftGenerator;
    private final FlowService flowService;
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
        String message = String.valueOf(body.getOrDefault("message", ""));
        WarehouseBuildPlan plan = warehouseReuseService.plan(message);
        FlowSaveRequest draft = flowDraftGenerator.fromPlan(
                body.get("name") != null ? String.valueOf(body.get("name")) : "draft",
                plan,
                message);
        return R.ok(flowService.saveFlow(draft));
    }

    @GetMapping("/rag/debug")
    public R<Object> ragDebug(@RequestParam String query) {
        return R.ok(hybridKnowledgeRetriever.retrieve(query, null, null));
    }
}